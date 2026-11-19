package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.nio.ByteBuffer;
import java.util.Base64;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.LdcInsnNode;

public final class JavaConstArray {
    private JavaConstArray() {}

    private static final char STRING_SEPARATOR = ',';

    public static Opt<String> fromElements(JavaDataDescriptor element, TList<CodeDynamicReg> elements) {
        if (elements.isEmpty()) return Opt.none();
        var values = new TList<Object>(elements.size());
        for (var e : elements) {
            if (!e.reg().desc.equals(element)) return Opt.none();
            var insns = new TList<JavaBytecodeInsn>();
            if (!flatInsns(e.code(), insns) || insns.size() != 1) return Opt.none();
            var insn = insns.get(0);
            if (!insn.args.isEmpty() || insn.out.optIsNone() || insn.out.optUnwrap().key != e.reg().key) {
                return Opt.none();
            }
            Object value;
            switch (insn.body) {
                case JavaBytecodeInsnBody.Node n -> {
                    switch (n.node()) {
                        case LdcInsnNode ldc -> value = ldc.cst;
                        default -> {
                            return Opt.none();
                        }
                    }
                }
                case JavaBytecodeInsnBody.Op o -> {
                    int op = o.opcode();
                    if (op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) {
                        value = op - Opcodes.ICONST_0;
                    } else if (op == Opcodes.LCONST_0 || op == Opcodes.LCONST_1) {
                        value = (long) (op - Opcodes.LCONST_0);
                    } else if (op >= Opcodes.FCONST_0 && op <= Opcodes.FCONST_2) {
                        value = (float) (op - Opcodes.FCONST_0);
                    } else if (op == Opcodes.DCONST_0 || op == Opcodes.DCONST_1) {
                        value = (double) (op - Opcodes.DCONST_0);
                    } else {
                        return Opt.none();
                    }
                }
                case JavaBytecodeInsnBody.Var x -> {
                    return Opt.none();
                }
                case JavaBytecodeInsnBody.VarIndexed x -> {
                    return Opt.none();
                }
                case JavaBytecodeInsnBody.New x -> {
                    return Opt.none();
                }
                case JavaBytecodeInsnBody.ArrayNew x -> {
                    return Opt.none();
                }
                case JavaBytecodeInsnBody.ArrayAlloc x -> {
                    return Opt.none();
                }
                case JavaBytecodeInsnBody.External x -> {
                    return Opt.none();
                }
            }
            values.add(value);
        }
        var encoder = Base64.getEncoder();
        int n = values.size();
        if (element.equals(JvmConstants.DESC_STRING)) {
            var lengths = ByteBuffer.allocate(n * Integer.BYTES);
            var text = new StringBuilder();
            for (var v : values) {
                switch (v) {
                    case String str -> {
                        lengths.putInt(str.length());
                        text.append(str);
                    }
                    default -> {
                        return Opt.none();
                    }
                }
            }
            return Opt.some(encoder.encodeToString(lengths.array()) + STRING_SEPARATOR + text);
        }
        int width =
                switch (element.value()) {
                    case "Z", "B" -> 1;
                    case "S", "C" -> 2;
                    case "I", "F" -> 4;
                    case "J", "D" -> 8;
                    default -> 0;
                };
        if (width == 0) return Opt.none();
        var buf = ByteBuffer.allocate(n * width);
        for (var v : values) {
            switch (v) {
                case Integer i -> {
                    switch (element.value()) {
                        case "Z" -> buf.put((byte) (i != 0 ? 1 : 0));
                        case "B" -> buf.put((byte) (int) i);
                        case "S" -> buf.putShort((short) (int) i);
                        case "C" -> buf.putChar((char) (int) i);
                        case "I" -> buf.putInt(i);
                        default -> {
                            return Opt.none();
                        }
                    }
                }
                case Long l -> {
                    if (!element.value().equals("J")) return Opt.none();
                    buf.putLong(l);
                }
                case Float f -> {
                    if (!element.value().equals("F")) return Opt.none();
                    buf.putFloat(f);
                }
                case Double d -> {
                    if (!element.value().equals("D")) return Opt.none();
                    buf.putDouble(d);
                }
                default -> {
                    return Opt.none();
                }
            }
        }
        return Opt.some(encoder.encodeToString(buf.array()));
    }

    private static boolean flatInsns(JavaBytecode code, TList<JavaBytecodeInsn> out) {
        return switch (code) {
            case CodeDynamic cd -> flatInsns(cd.code(), out);
            case JavaBytecodeSequence seq -> {
                for (var child : seq.children) {
                    if (!flatInsns(child, out)) yield false;
                }
                yield true;
            }
            case JavaBytecodeInsn insn -> {
                out.add(insn);
                yield true;
            }
            case JavaBytecodeLand x -> false;
            case JavaBytecodeJump x -> false;
            case JavaBytecodeBranch x -> false;
            case JavaBytecodeReturn x -> false;
            case JavaBytecodeThrow x -> false;
            case JavaBytecodeGuarded x -> false;
            case JavaBytecodeDefSet x -> false;
        };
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
