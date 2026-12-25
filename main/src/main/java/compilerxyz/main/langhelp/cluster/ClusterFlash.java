package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Base64;

public final class ClusterFlash {
    public static final String MAGIC = "ALLIGATORUS-META";
    public static final int LAYOUT_VERSION = 1;
    public static final String PARTITION_ESP = "allig-esp";
    public static final String PARTITION_ROOT_PREFIX = "allig-root-";
    public static final String PARTITION_META = "allig-meta";
    public static final int CONTROL_PORT = 7301;
    public static final String WORKER_JOBS_CGROUP = "/sys/fs/cgroup/system.slice/puteron.service/jobs";

    private static final int HEADER_SIZE = 24;
    private static final int COPY_CHUNK = 1 << 22;

    public ClusterFlash() {}

    public record Partition(String name, long firstLba, long lastLba) {}

    public record Gpt(int sectorSize, TList<Partition> partitions) {
        public Opt<Partition> gptFind(String name) {
            for (var partition : partitions) {
                if (partition.name().equals(name)) return Opt.some(partition);
            }
            return Opt.none();
        }

        public Opt<Partition> gptFindRoot() {
            for (var partition : partitions) {
                if (partition.name().startsWith(PARTITION_ROOT_PREFIX)) return Opt.some(partition);
            }
            return Opt.none();
        }
    }

    public record Meta(String role, String fingerprint, TOrderedMap<String, byte[]> files) {}

    public record Member(String fingerprint, String role, String name) {}

    public sealed interface Identity {
        record Worker(String controlHost, int controlPort, String controlFingerprint, String name)
                implements Identity {}

        record Control(TList<Member> members) implements Identity {}
    }

    public static Result<Opt<Gpt>, String> gptRead(Path device) {
        try (var channel = FileChannel.open(device, StandardOpenOption.READ)) {
            for (var sectorSize : new int[] {512, 4096}) {
                if (channel.size() < 2L * sectorSize) continue;
                var header = ByteBuffer.allocate(sectorSize).order(ByteOrder.LITTLE_ENDIAN);
                channel.read(header, sectorSize);
                header.flip();
                var signature = new byte[8];
                header.get(0, signature);
                if (!new String(signature, StandardCharsets.US_ASCII).equals("EFI PART")) continue;
                var entriesLba = header.getLong(72);
                var entryCount = header.getInt(80);
                var entrySize = header.getInt(84);
                var entries = ByteBuffer.allocate(entryCount * entrySize).order(ByteOrder.LITTLE_ENDIAN);
                channel.read(entries, entriesLba * sectorSize);
                var partitions = new TList<Partition>();
                for (int i = 0; i < entryCount; i++) {
                    var base = i * entrySize;
                    var empty = true;
                    for (int j = 0; j < 16; j++) {
                        if (entries.get(base + j) != 0) empty = false;
                    }
                    if (empty) continue;
                    var nameBytes = new byte[72];
                    entries.get(base + 56, nameBytes);
                    var name = new String(nameBytes, StandardCharsets.UTF_16LE);
                    var end = name.indexOf('\0');
                    if (end >= 0) name = name.substring(0, end);
                    partitions.add(new Partition(name, entries.getLong(base + 32), entries.getLong(base + 40)));
                }
                return Result.ok(Opt.some(new Gpt(sectorSize, partitions)));
            }
            return Result.ok(Opt.none());
        } catch (IOException e) {
            return Result.err("cannot read the partition table of " + device + ": " + e.getMessage());
        }
    }

    byte[] metaEncode(Meta meta) {
        var files = new TOrderedMap<String, JsonValue>();
        for (var entry : meta.files().entrySet()) {
            files.put(entry.getKey(), new JsonValueString(Base64.getEncoder().encodeToString(entry.getValue())));
        }
        var object = new TOrderedMap<String, JsonValue>();
        object.put("role", new JsonValueString(meta.role()));
        object.put("fingerprint", new JsonValueString(meta.fingerprint()));
        object.put("layout", new JsonValueNumberInt(LAYOUT_VERSION));
        object.put("files", new JsonValueObject(files));
        var payload = JsonValues.serialize(new JsonValueObject(object)).getBytes(StandardCharsets.UTF_8);
        var out = ByteBuffer.allocate(HEADER_SIZE + payload.length).order(ByteOrder.LITTLE_ENDIAN);
        out.put(MAGIC.getBytes(StandardCharsets.US_ASCII));
        out.putInt(LAYOUT_VERSION);
        out.putInt(payload.length);
        out.put(payload);
        return out.array();
    }

    private static Result<Opt<Meta>, String> metaDecode(FileChannel channel, long offset, long limit)
            throws IOException {
        if (limit < HEADER_SIZE) return Result.ok(Opt.none());
        var header = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        channel.read(header, offset);
        header.flip();
        var magic = new byte[MAGIC.length()];
        header.get(magic);
        if (!new String(magic, StandardCharsets.US_ASCII).equals(MAGIC)) return Result.ok(Opt.none());
        var version = header.getInt();
        if (version != LAYOUT_VERSION) {
            return Result.err("the metadata partition has layout version " + version + "; this compiler writes "
                    + LAYOUT_VERSION);
        }
        var length = header.getInt();
        if (length < 0 || length > limit - HEADER_SIZE) return Result.err("the metadata partition is truncated");
        var payload = ByteBuffer.allocate(length);
        channel.read(payload, offset + HEADER_SIZE);
        var object = JsonValues.object(
                JsonValues.parse(new String(payload.array(), StandardCharsets.UTF_8)), Json.FieldPath.root());
        var at = Json.FieldPath.root();
        var files = new TOrderedMap<String, byte[]>();
        for (var entry : JsonValues.object(object.getOpt("files").optUnwrap(), at.field("files"))
                .entrySet()) {
            files.put(
                    entry.getKey(), Base64.getDecoder().decode(JsonValues.string(entry.getValue(), at.field("files"))));
        }
        return Result.ok(Opt.some(new Meta(
                JsonValues.string(object.getOpt("role").optUnwrap(), at.field("role")),
                JsonValues.string(object.getOpt("fingerprint").optUnwrap(), at.field("fingerprint")),
                files)));
    }

    public static Result<Opt<Meta>, String> metaRead(Path device, Gpt gpt) {
        var partition = gpt.gptFind(PARTITION_META);
        if (partition.optIsNone()) return Result.ok(Opt.none());
        try (var channel = FileChannel.open(device, StandardOpenOption.READ)) {
            var offset = partition.optUnwrap().firstLba() * gpt.sectorSize();
            var limit = (partition.optUnwrap().lastLba() - partition.optUnwrap().firstLba() + 1) * gpt.sectorSize();
            return metaDecode(channel, offset, limit);
        } catch (IOException | RuntimeException e) {
            return Result.err("cannot read the metadata partition of " + device + ": " + e.getMessage());
        }
    }

    public static Result<Meta, String> metaExtract(Path partitionDevice, Path dir) {
        try (var channel = FileChannel.open(partitionDevice, StandardOpenOption.READ)) {
            var decoded = metaDecode(channel, 0, channel.size());
            switch (decoded) {
                case Result.Err<Opt<Meta>, String> result -> {
                    return Result.err(result.error());
                }
                case Result.Ok<Opt<Meta>, String> result -> {
                    if (result.value().optIsNone()) {
                        return Result.err(partitionDevice + " holds no alligatorus metadata");
                    }
                    Files.createDirectories(dir);
                    for (var entry : result.value().optUnwrap().files().entrySet()) {
                        Files.write(dir.resolve(entry.getKey()), entry.getValue());
                    }
                    return Result.ok(result.value().optUnwrap());
                }
            }
        } catch (IOException | RuntimeException e) {
            return Result.err("cannot read " + partitionDevice + ": " + e.getMessage());
        }
    }

    private static void copyRange(FileChannel from, long fromOffset, FileChannel to, long toOffset, long length)
            throws IOException {
        var buffer = ByteBuffer.allocate((int) Math.min(COPY_CHUNK, length));
        var done = 0L;
        while (done < length) {
            buffer.clear();
            buffer.limit((int) Math.min(buffer.capacity(), length - done));
            var read = from.read(buffer, fromOffset + done);
            if (read < 0) throw new IOException("unexpected end of the image");
            buffer.flip();
            while (buffer.hasRemaining()) to.write(buffer, toOffset + done + (read - buffer.remaining()));
            done += read;
        }
    }

    private static String identityRole(Identity identity) {
        return switch (identity) {
            case Identity.Worker identityVariant -> "worker";
            case Identity.Control identityVariant -> "control";
        };
    }

    Meta metaFor(Identity identity, ClusterKeys keys) throws IOException {
        var files = new TOrderedMap<String, byte[]>();
        var keysDir = Files.createTempDirectory("allig-flash-keys");
        keys.clusterKeysWrite(keysDir);
        files.put(ClusterKeys.KEY_FILE, Files.readAllBytes(keysDir.resolve(ClusterKeys.KEY_FILE)));
        files.put(ClusterKeys.CERTIFICATE_FILE, Files.readAllBytes(keysDir.resolve(ClusterKeys.CERTIFICATE_FILE)));
        Files.delete(keysDir.resolve(ClusterKeys.KEY_FILE));
        Files.delete(keysDir.resolve(ClusterKeys.CERTIFICATE_FILE));
        Files.delete(keysDir);
        var role = identityRole(identity);
        var config = new TOrderedMap<String, JsonValue>();
        config.put("keys", new JsonValueString("."));
        switch (identity) {
            case Identity.Worker identityVariant -> {
                var control = new TOrderedMap<String, JsonValue>();
                control.put("host", new JsonValueString(identityVariant.controlHost()));
                control.put("port", new JsonValueNumberInt(identityVariant.controlPort()));
                control.put("fingerprint", new JsonValueString(identityVariant.controlFingerprint()));
                config.put("control", new JsonValueObject(control));
                config.put("name", new JsonValueString(identityVariant.name()));
                var jobs = new TOrderedMap<String, JsonValue>();
                jobs.put("isolation", new JsonValueString("cgroup"));
                jobs.put("cgroup", new JsonValueString(WORKER_JOBS_CGROUP));
                config.put("jobs", new JsonValueObject(jobs));
            }
            case Identity.Control identityVariant -> {
                var listen = new TOrderedMap<String, JsonValue>();
                listen.put("host", new JsonValueString("0.0.0.0"));
                listen.put("port", new JsonValueNumberInt(CONTROL_PORT));
                config.put("listen", new JsonValueObject(listen));
                config.put("cache", new JsonValueString("/var/lib/alligatorus/data/cache"));
                config.put("disk_keys", new JsonValueString("/var/lib/alligatorus/data/disk-keys"));
                var members = new TList<JsonValue>();
                for (var member : identityVariant.members()) {
                    var object = new TOrderedMap<String, JsonValue>();
                    object.put("fingerprint", new JsonValueString(member.fingerprint()));
                    object.put("role", new JsonValueString(member.role()));
                    object.put("name", new JsonValueString(member.name()));
                    members.add(new JsonValueObject(object));
                }
                config.put("members", new JsonValueArray(members));
            }
        }
        files.put(
                role + ".json",
                JsonValues.serialize(new JsonValueObject(config)).getBytes(StandardCharsets.UTF_8));
        return new Meta(role, keys.clusterKeysFingerprint(), files);
    }

    public Result<String, String> flash(Path device, Path image, Opt<Identity> init, boolean force) {
        Opt<Gpt> deviceGpt;
        switch (gptRead(device)) {
            case Result.Ok<Opt<Gpt>, String> result -> deviceGpt = result.value();
            case Result.Err<Opt<Gpt>, String> result -> {
                return Result.err(result.error());
            }
        }
        Opt<Meta> existing = Opt.none();
        if (deviceGpt.optIsSome()) {
            switch (metaRead(device, deviceGpt.optUnwrap())) {
                case Result.Ok<Opt<Meta>, String> result -> existing = result.value();
                case Result.Err<Opt<Meta>, String> result -> {
                    if (!force) return Result.err(result.error() + "; pass --force to flash over it");
                }
            }
        }
        Gpt imageGpt;
        switch (gptRead(image)) {
            case Result.Ok<Opt<Gpt>, String> result -> {
                if (result.value().optIsNone()) return Result.err(image + " has no GPT partition table");
                imageGpt = result.value().optUnwrap();
            }
            case Result.Err<Opt<Gpt>, String> result -> {
                return Result.err(result.error());
            }
        }
        for (var name : new String[] {PARTITION_ESP, PARTITION_META}) {
            if (imageGpt.gptFind(name).optIsNone()) return Result.err(image + " has no partition " + name);
        }
        if (imageGpt.gptFindRoot().optIsNone()) {
            return Result.err(image + " has no partition " + PARTITION_ROOT_PREFIX + "ROLE");
        }
        var imageRole = imageGpt.gptFindRoot().optUnwrap().name().substring(PARTITION_ROOT_PREFIX.length());
        if (init.optIsNone()) {
            if (existing.optIsNone() || deviceGpt.optIsNone()) {
                return Result.err(device + " holds no alligatorus metadata; pass --init to set the node up");
            }
            if (!existing.optUnwrap().role().equals(imageRole)) {
                return Result.err(device + " is a " + existing.optUnwrap().role() + " node; " + image + " is a "
                        + imageRole + " image");
            }
            var gpt = deviceGpt.optUnwrap();
            try (var from = FileChannel.open(image, StandardOpenOption.READ);
                    var to = FileChannel.open(device, StandardOpenOption.WRITE)) {
                for (var name : new String[] {
                    PARTITION_ESP, imageGpt.gptFindRoot().optUnwrap().name()
                }) {
                    var source = imageGpt.gptFind(name).optUnwrap();
                    var target = gpt.gptFind(name);
                    if (target.optIsNone()) return Result.err(device + " has no partition " + name);
                    var length = (source.lastLba() - source.firstLba() + 1) * imageGpt.sectorSize();
                    var room =
                            (target.optUnwrap().lastLba() - target.optUnwrap().firstLba() + 1) * gpt.sectorSize();
                    if (length > room) {
                        return Result.err("the image's " + name + " (" + length + " bytes) does not fit the device's ("
                                + room + " bytes)");
                    }
                    copyRange(
                            from,
                            source.firstLba() * imageGpt.sectorSize(),
                            to,
                            target.optUnwrap().firstLba() * gpt.sectorSize(),
                            length);
                }
                to.force(true);
            } catch (IOException e) {
                return Result.err("writing " + device + ": " + e.getMessage());
            }
            return Result.ok("rewrote the OS of the " + existing.optUnwrap().role() + " node "
                    + existing.optUnwrap().fingerprint() + "; its metadata is unchanged");
        }
        if (existing.optIsSome() && !force) {
            return Result.err(device + " is already the " + existing.optUnwrap().role() + " node "
                    + existing.optUnwrap().fingerprint() + "; flash without --init to update its OS, or pass --force"
                    + " to replace its identity");
        }
        if (!identityRole(init.optUnwrap()).equals(imageRole)) {
            return Result.err("--role " + identityRole(init.optUnwrap()) + " does not match the " + imageRole
                    + " image " + image);
        }
        var keys = ClusterKeys.generate("alligatorus-" + identityRole(init.optUnwrap()));
        try (var from = FileChannel.open(image, StandardOpenOption.READ);
                var to = FileChannel.open(device, StandardOpenOption.WRITE)) {
            copyRange(from, 0, to, 0, from.size());
            to.force(true);
        } catch (IOException e) {
            return Result.err("writing " + device + ": " + e.getMessage());
        }
        Gpt written;
        switch (gptRead(device)) {
            case Result.Ok<Opt<Gpt>, String> result -> {
                if (result.value().optIsNone()) return Result.err(device + " shows no partition table after flashing");
                written = result.value().optUnwrap();
            }
            case Result.Err<Opt<Gpt>, String> result -> {
                return Result.err(result.error());
            }
        }
        var meta = written.gptFind(PARTITION_META).optUnwrap();
        try (var to = FileChannel.open(device, StandardOpenOption.WRITE)) {
            var blob = metaEncode(metaFor(init.optUnwrap(), keys));
            var room = (meta.lastLba() - meta.firstLba() + 1) * written.sectorSize();
            if (blob.length > room) return Result.err("the metadata does not fit the metadata partition");
            var buffer = ByteBuffer.wrap(blob);
            var offset = meta.firstLba() * written.sectorSize();
            while (buffer.hasRemaining()) offset += to.write(buffer, offset);
            to.force(true);
        } catch (IOException e) {
            return Result.err("writing the metadata partition of " + device + ": " + e.getMessage());
        }
        return Result.ok(keys.clusterKeysFingerprint());
    }
}
