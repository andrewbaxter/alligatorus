package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import java.nio.ByteBuffer;
import java.util.Base64;

public final class JavaConstArray {
    private JavaConstArray() {}

    private static final char STRING_SEPARATOR = ',';

    public static boolean encodable(JavaDataDescriptor element) {
        if (element.equals(JvmConstants.DESC_STRING)) return true;
        return switch (element.value()) {
            case "Z", "B", "S", "I", "J", "F", "D" -> true;
            default -> false;
        };
    }

    public static String encode(JavaDataDescriptor element, TList<Object> values) {
        var encoder = Base64.getEncoder();
        int n = values.size();
        if (element.equals(JvmConstants.DESC_STRING)) {
            var lengths = ByteBuffer.allocate(n * Integer.BYTES);
            var text = new StringBuilder();
            for (var v : values) {
                var str = MustCast.mustCast(String.class, v);
                lengths.putInt(str.length());
                text.append(str);
            }
            return encoder.encodeToString(lengths.array()) + STRING_SEPARATOR + text;
        }
        var buf = ByteBuffer.allocate(n * element.packedWidth());
        for (var v : values) {
            switch (element.value()) {
                case "Z" -> buf.put((byte) (MustCast.mustCast(Boolean.class, v) ? 1 : 0));
                case "B" -> buf.put(MustCast.mustCast(Number.class, v).byteValue());
                case "S" -> buf.putShort(MustCast.mustCast(Number.class, v).shortValue());
                case "I" -> buf.putInt(MustCast.mustCast(Number.class, v).intValue());
                case "J" -> buf.putLong(MustCast.mustCast(Number.class, v).longValue());
                case "F" -> buf.putFloat(MustCast.mustCast(Number.class, v).floatValue());
                case "D" -> buf.putDouble(MustCast.mustCast(Number.class, v).doubleValue());
                default -> throw new IllegalStateException("JavaConstArray: no constant encoding for " + element);
            }
        }
        return encoder.encodeToString(buf.array());
    }

    @CodegenDescriptor
    public static Object decode(String descriptor, String payload) {
        var decoder = Base64.getDecoder();
        switch (descriptor) {
            case "Z" -> {
                var bytes = decoder.decode(payload);
                var out = new boolean[bytes.length];
                for (int i = 0; i < bytes.length; i++) out[i] = bytes[i] != 0;
                return out;
            }
            case "B" -> {
                return decoder.decode(payload);
            }
            case "S" -> {
                var buf = ByteBuffer.wrap(decoder.decode(payload)).asShortBuffer();
                var out = new short[buf.remaining()];
                buf.get(out);
                return out;
            }
            case "C" -> {
                var buf = ByteBuffer.wrap(decoder.decode(payload)).asCharBuffer();
                var out = new char[buf.remaining()];
                buf.get(out);
                return out;
            }
            case "I" -> {
                var buf = ByteBuffer.wrap(decoder.decode(payload)).asIntBuffer();
                var out = new int[buf.remaining()];
                buf.get(out);
                return out;
            }
            case "J" -> {
                var buf = ByteBuffer.wrap(decoder.decode(payload)).asLongBuffer();
                var out = new long[buf.remaining()];
                buf.get(out);
                return out;
            }
            case "F" -> {
                var buf = ByteBuffer.wrap(decoder.decode(payload)).asFloatBuffer();
                var out = new float[buf.remaining()];
                buf.get(out);
                return out;
            }
            case "D" -> {
                var buf = ByteBuffer.wrap(decoder.decode(payload)).asDoubleBuffer();
                var out = new double[buf.remaining()];
                buf.get(out);
                return out;
            }
            default -> {
                if (!descriptor.equals(JvmConstants.DESC_STRING.value())) {
                    throw new IllegalStateException("no compact constant decoding for " + descriptor);
                }
                int split = payload.indexOf(STRING_SEPARATOR);
                var lengths = ByteBuffer.wrap(decoder.decode(payload.substring(0, split)))
                        .asIntBuffer();
                var out = new String[lengths.remaining()];
                int at = split + 1;
                for (int i = 0; i < out.length; i++) {
                    int len = lengths.get();
                    out[i] = payload.substring(at, at + len);
                    at += len;
                }
                return out;
            }
        }
    }
}
