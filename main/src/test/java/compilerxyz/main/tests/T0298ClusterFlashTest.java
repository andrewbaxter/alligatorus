package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.langhelp.cluster.ClusterFlash;
import compilerxyz.main.langhelp.cluster.ClusterKeys;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.zip.CRC32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0298ClusterFlashTest {
    private static final int SECTOR = 512;
    private static final int ENTRIES = 128;
    private static final int ENTRY_SIZE = 128;
    private static final long SECTORS_TOTAL = 128;

    private record Layout(String name, long firstLba, long lastLba) {}

    private static void fill(Path file, Layout layout, byte value) throws IOException {
        var bytes = new byte[(int) ((layout.lastLba() - layout.firstLba() + 1) * SECTOR)];
        Arrays.fill(bytes, value);
        try (var channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            channel.write(ByteBuffer.wrap(bytes), layout.firstLba() * SECTOR);
        }
    }

    private static byte[] read(Path file, Layout layout) throws IOException {
        var buffer = ByteBuffer.allocate((int) ((layout.lastLba() - layout.firstLba() + 1) * SECTOR));
        try (var channel = FileChannel.open(file, StandardOpenOption.READ)) {
            channel.read(buffer, layout.firstLba() * SECTOR);
        }
        return buffer.array();
    }

    private static Path image(Path tmp, byte rootFill) throws IOException {
        return image(tmp, rootFill, "worker");
    }

    private static Path image(Path tmp, byte rootFill, String role) throws IOException {
        var image = tmp.resolve("image-" + role + "-" + rootFill + ".raw");
        var layouts = TList.of(
                new Layout(ClusterFlash.PARTITION_ESP, 34, 41),
                new Layout(ClusterFlash.PARTITION_ROOT_PREFIX + role, 42, 57),
                new Layout(ClusterFlash.PARTITION_META, 58, 73),
                new Layout("allig-data", 74, 89));
        var entries = ByteBuffer.allocate(ENTRIES * ENTRY_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        var index = 0;
        for (var layout : layouts) {
            var base = index * ENTRY_SIZE;
            for (int i = 0; i < 32; i++) entries.put(base + i, (byte) (index + 1));
            entries.putLong(base + 32, layout.firstLba());
            entries.putLong(base + 40, layout.lastLba());
            var name = layout.name().getBytes(StandardCharsets.UTF_16LE);
            entries.put(base + 56, name, 0, name.length);
            index++;
        }
        var entriesCrc = new CRC32();
        entriesCrc.update(entries.array());
        var header = ByteBuffer.allocate(SECTOR).order(ByteOrder.LITTLE_ENDIAN);
        header.put(0, "EFI PART".getBytes(StandardCharsets.US_ASCII));
        header.putInt(8, 0x00010000);
        header.putInt(12, 92);
        header.putLong(24, 1);
        header.putLong(32, SECTORS_TOTAL - 1);
        header.putLong(40, 34);
        header.putLong(48, SECTORS_TOTAL - 34);
        header.putLong(72, 2);
        header.putInt(80, ENTRIES);
        header.putInt(84, ENTRY_SIZE);
        header.putInt(88, (int) entriesCrc.getValue());
        var headerCrc = new CRC32();
        headerCrc.update(header.array(), 0, 92);
        header.putInt(16, (int) headerCrc.getValue());
        try (var channel = FileChannel.open(
                image, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            channel.write(header, SECTOR);
            channel.write(entries, 2L * SECTOR);
            channel.write(ByteBuffer.wrap(new byte[SECTOR]), (SECTORS_TOTAL - 1) * SECTOR);
        }

        fill(image, layouts.get(0), (byte) 1);
        fill(image, layouts.get(1), rootFill);
        return image;
    }

    @Test
    public void test02980InitThenOsOnlyRewrite(@TempDir Path tmp) throws IOException {
        var device = tmp.resolve("device.raw");
        Files.write(device, new byte[128 * SECTOR]);
        var blank = new ClusterFlash().flash(device, image(tmp, (byte) 7), Opt.none(), false);
        assertTrue(blank.resultIsErr(), "a blank device needs --init");
        var identity = new ClusterFlash.Identity.Worker("control.example", 7301, "cc", "w1");
        String fingerprint;
        switch (new ClusterFlash().flash(device, image(tmp, (byte) 7), Opt.some(identity), false)) {
            case Result.Ok<String, String> result -> fingerprint = result.value();
            case Result.Err<String, String> result -> throw new AssertionError(result.error());
        }
        assertEquals(64, fingerprint.length());
        var root = new Layout(ClusterFlash.PARTITION_ROOT_PREFIX + "worker", 42, 57);
        assertEquals((byte) 7, read(device, root)[0]);
        var gpt = ClusterFlash.gptRead(device);
        ClusterFlash.Meta meta;
        switch (gpt) {
            case Result.Ok<Opt<ClusterFlash.Gpt>, String> result -> {
                switch (ClusterFlash.metaRead(device, result.value().optUnwrap())) {
                    case Result.Ok<Opt<ClusterFlash.Meta>, String> read ->
                        meta = read.value().optUnwrap();
                    case Result.Err<Opt<ClusterFlash.Meta>, String> read -> throw new AssertionError(read.error());
                }
            }
            case Result.Err<Opt<ClusterFlash.Gpt>, String> result -> throw new AssertionError(result.error());
        }
        assertEquals("worker", meta.role());
        assertEquals(fingerprint, meta.fingerprint());
        var extracted = tmp.resolve("extracted");
        var metaLayout = new Layout(ClusterFlash.PARTITION_META, 58, 73);
        var partition = tmp.resolve("meta.part");
        Files.write(partition, read(device, metaLayout));
        switch (ClusterFlash.metaExtract(partition, extracted)) {
            case Result.Ok<ClusterFlash.Meta, String> result -> {}
            case Result.Err<ClusterFlash.Meta, String> result -> throw new AssertionError(result.error());
        }
        switch (ClusterKeys.read(extracted)) {
            case Result.Ok<ClusterKeys, String> result ->
                assertEquals(fingerprint, result.value().clusterKeysFingerprint());
            case Result.Err<ClusterKeys, String> result -> throw new AssertionError(result.error());
        }
        assertTrue(Files.readString(extracted.resolve("worker.json")).contains("control.example"));
        assertTrue(
                Files.readString(extracted.resolve("worker.json")).contains(ClusterFlash.WORKER_JOBS_CGROUP),
                "the image worker contains its jobs in the delegated cgroup");
        var again = new ClusterFlash().flash(device, image(tmp, (byte) 9), Opt.some(identity), false);
        assertTrue(again.resultIsErr(), "--init over an existing node is refused without --force");
        switch (new ClusterFlash().flash(device, image(tmp, (byte) 9), Opt.none(), false)) {
            case Result.Ok<String, String> result -> assertTrue(result.value().contains(fingerprint));
            case Result.Err<String, String> result -> throw new AssertionError(result.error());
        }
        assertEquals((byte) 9, read(device, root)[0]);
        assertArrayEquals(read(device, metaLayout), Files.readAllBytes(partition), "metadata untouched");
        var wrongImage = new ClusterFlash().flash(device, image(tmp, (byte) 9, "control"), Opt.none(), false);
        assertTrue(wrongImage.resultIsErr(), "a control image is refused for a worker node");
        var wrongRole = new ClusterFlash()
                .flash(device, image(tmp, (byte) 3), Opt.some(new ClusterFlash.Identity.Control(TList.of())), true);
        assertTrue(wrongRole.resultIsErr(), "--role control is refused with a worker image");
        var replaced = new ClusterFlash()
                .flash(
                        device,
                        image(tmp, (byte) 3, "control"),
                        Opt.some(new ClusterFlash.Identity.Control(TList.of())),
                        true);
        assertTrue(replaced.resultIsOk(), replaced.toString());
        assertEquals((byte) 3, read(device, root)[0]);
    }
}
