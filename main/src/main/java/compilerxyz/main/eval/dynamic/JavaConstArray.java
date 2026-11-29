package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.annotations.CodegenDescriptor;
import java.nio.ByteBuffer;
import java.util.Base64;

public final class JavaConstArray {
    private JavaConstArray() {}

    public static final char STRING_SEPARATOR = ',';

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
