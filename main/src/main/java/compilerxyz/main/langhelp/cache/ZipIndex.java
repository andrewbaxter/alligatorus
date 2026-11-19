package compilerxyz.main.langhelp.cache;

import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

public final class ZipIndex {
    private static final int SIG_LOCAL = 0x04034b50;
    private static final int SIG_CENTRAL = 0x02014b50;
    private static final int SIG_END = 0x06054b50;
    private static final int SIG_END64 = 0x06064b50;
    private static final int SIG_END64_LOCATOR = 0x07064b50;
    private static final long MAGIC32 = 0xFFFFFFFFL;
    private static final int MAGIC16 = 0xFFFF;

    private record Entry(
            String name,
            int flags,
            int method,
            long crc,
            long sizeCompressed,
            long sizeUncompressed,
            long offsetLocal) {}

    private final byte[] bytes;
    private final TMap<String, Entry> entries;
    private final TSet<String> directories;

    private static int u16(byte[] b, long at) {
        var i = Math.toIntExact(at);
        return (b[i] & 0xFF) | (b[i + 1] & 0xFF) << 8;
    }

    private static long u32(byte[] b, long at) {
        return u16(b, at) | (long) u16(b, at + 2) << 16;
    }

    private static long u64(byte[] b, long at) {
        var value = u32(b, at) | u32(b, at + 4) << 32;
        if (value < 0) throw new IllegalStateException("zip: 64-bit field out of range at " + at);
        return value;
    }

    public ZipIndex(byte[] bytes) {
        var end = -1L;
        for (long at = bytes.length - 22L; at >= 0 && at >= bytes.length - 22L - MAGIC16; at--) {
            if (u32(bytes, at) == SIG_END && at + 22 + u16(bytes, at + 20) == bytes.length) {
                end = at;
                break;
            }
        }
        if (end < 0) throw new IllegalStateException("zip: end of central directory not found");
        long count = u16(bytes, end + 10);
        var centralSize = u32(bytes, end + 12);
        var centralOffset = u32(bytes, end + 16);
        if (count == MAGIC16 || centralSize == MAGIC32 || centralOffset == MAGIC32) {
            if (end < 20 || u32(bytes, end - 20) != SIG_END64_LOCATOR) {
                throw new IllegalStateException("zip: saturated end record without a zip64 locator");
            }
            var end64 = u64(bytes, end - 20 + 8);
            if (u32(bytes, end64) != SIG_END64) throw new IllegalStateException("zip: zip64 end record missing");
            count = u64(bytes, end64 + 32);
            centralSize = u64(bytes, end64 + 40);
            centralOffset = u64(bytes, end64 + 48);
        }
        if (centralOffset + centralSize > bytes.length) {
            throw new IllegalStateException("zip: central directory out of range");
        }
        var entries = new TMap<String, Entry>(Math.toIntExact(count * 2));
        var directories = new TSet<String>();
        var at = centralOffset;
        var decoder = StandardCharsets.UTF_8.newDecoder();
        for (long i = 0; i < count; i++) {
            if (u32(bytes, at) != SIG_CENTRAL) throw new IllegalStateException("zip: bad central entry at " + at);
            var flags = u16(bytes, at + 8);
            var method = u16(bytes, at + 10);
            var crc = u32(bytes, at + 16);
            var sizeCompressed = u32(bytes, at + 20);
            var sizeUncompressed = u32(bytes, at + 24);
            var nameLen = u16(bytes, at + 28);
            var extraLen = u16(bytes, at + 30);
            var commentLen = u16(bytes, at + 32);
            var offsetLocal = u32(bytes, at + 42);
            String name;
            try {
                name = decoder.decode(ByteBuffer.wrap(bytes, Math.toIntExact(at + 46), nameLen))
                        .toString();
            } catch (CharacterCodingException e) {
                throw new IllegalStateException("zip: entry name is not UTF-8 at " + at, e);
            }
            var extra = at + 46 + nameLen;
            var extraEnd = extra + extraLen;
            while (extra + 4 <= extraEnd) {
                var id = u16(bytes, extra);
                var len = u16(bytes, extra + 2);
                if (id == 0x0001) {
                    var field = extra + 4;
                    if (sizeUncompressed == MAGIC32) {
                        sizeUncompressed = u64(bytes, field);
                        field += 8;
                    }
                    if (sizeCompressed == MAGIC32) {
                        sizeCompressed = u64(bytes, field);
                        field += 8;
                    }
                    if (offsetLocal == MAGIC32) {
                        offsetLocal = u64(bytes, field);
                    }
                }
                extra += 4 + len;
            }
            if (entries.getOpt(name).optIsNone()) {
                entries.put(name, new Entry(name, flags, method, crc, sizeCompressed, sizeUncompressed, offsetLocal));
            }
            for (var slash = name.indexOf('/'); slash >= 0; slash = name.indexOf('/', slash + 1)) {
                directories.add(name.substring(0, slash + 1));
            }
            at = extraEnd + commentLen;
        }
        this.bytes = bytes;
        this.entries = entries;
        this.directories = directories;
    }

    public byte[] zipIndexBytes() {
        return bytes;
    }

    public boolean zipIndexHasDirectory(String prefix) {
        return directories.contains(prefix);
    }

    public boolean zipIndexHasEntry(String name) {
        return entries.getOpt(name).optIsSome();
    }

    public Result<byte[], String> zipIndexEntryBytes(String name) {
        var found = entries.getOpt(name);
        if (found.optIsNone()) return Result.err("bundle entry not found: " + name);
        var entry = found.optUnwrap();
        if ((entry.flags() & 1) != 0) throw new IllegalStateException("zip: encrypted entry " + entry.name());
        var local = entry.offsetLocal();
        if (u32(bytes, local) != SIG_LOCAL) throw new IllegalStateException("zip: bad local header " + entry.name());
        var dataStart = Math.toIntExact(local + 30 + u16(bytes, local + 26) + u16(bytes, local + 28));
        var sizeCompressed = Math.toIntExact(entry.sizeCompressed());
        var sizeUncompressed = Math.toIntExact(entry.sizeUncompressed());
        if ((long) dataStart + sizeCompressed > bytes.length) {
            throw new IllegalStateException("zip: entry data out of range " + entry.name());
        }
        byte[] out;
        switch (entry.method()) {
            case 0 -> {
                if (sizeCompressed != sizeUncompressed) {
                    throw new IllegalStateException("zip: stored entry size mismatch " + entry.name());
                }
                out = Arrays.copyOfRange(bytes, dataStart, dataStart + sizeCompressed);
            }
            case 8 -> {
                var buffer = new byte[sizeUncompressed + 1];
                var inflater = new Inflater(true);
                try {
                    inflater.setInput(bytes, dataStart, sizeCompressed);
                    var written = 0;
                    var padded = false;
                    while (!inflater.finished()) {
                        var n = inflater.inflate(buffer, written, buffer.length - written);
                        written += n;
                        if (written > sizeUncompressed) {
                            throw new IllegalStateException("zip: entry inflates past its size " + entry.name());
                        }
                        if (n == 0 && !inflater.finished()) {
                            if (!inflater.needsInput() || padded) {
                                throw new IllegalStateException("zip: truncated deflate data " + entry.name());
                            }
                            inflater.setInput(new byte[1]);
                            padded = true;
                        }
                    }
                    if (written != sizeUncompressed) {
                        throw new IllegalStateException("zip: entry size mismatch " + entry.name());
                    }
                } catch (DataFormatException e) {
                    throw new IllegalStateException("zip: invalid deflate data " + entry.name(), e);
                } finally {
                    inflater.end();
                }
                out = Arrays.copyOf(buffer, sizeUncompressed);
            }
            default ->
                throw new IllegalStateException(
                        "zip: unsupported compression method " + entry.method() + " for " + entry.name());
        }
        var crc = new CRC32();
        crc.update(out);
        if (crc.getValue() != entry.crc()) throw new IllegalStateException("zip: crc mismatch " + entry.name());
        return Result.ok(out);
    }
}
