package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import java.nio.ByteBuffer;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

@BuiltinFull(uniqueId = 6014L)
public record JavaDataDescriptor(String value) {
    public static final JavaDataDescriptor DESC_VOID = new JavaDataDescriptor("V");
    public static final JavaDataDescriptor DESC_INT = new JavaDataDescriptor("I");
    public static final JavaDataDescriptor DESC_BYTE = new JavaDataDescriptor("B");
    public static final JavaDataDescriptor DESC_CHAR = new JavaDataDescriptor("C");
    public static final JavaDataDescriptor DESC_SHORT = new JavaDataDescriptor("S");
    public static final JavaDataDescriptor DESC_LONG = new JavaDataDescriptor("J");
    public static final JavaDataDescriptor DESC_BOOL = new JavaDataDescriptor("Z");
    public static final JavaDataDescriptor DESC_FLOAT = new JavaDataDescriptor("F");
    public static final JavaDataDescriptor DESC_DOUBLE = new JavaDataDescriptor("D");

    public static JavaDataDescriptor create(String value) {
        return new JavaDataDescriptor(value);
    }

    public static JavaDataDescriptor fromJVMName(JavaInternalName name) {
        return new JavaDataDescriptor("L" + name.value() + ";");
    }

    public static JavaDataDescriptor fromInternalName(JavaInternalName name) {
        return fromJVMName(name);
    }

    public static JavaDataDescriptor fromClass(Class<?> t) {
        if (t.isPrimitive()) {
            return switch (t.getName()) {
                case "int" -> DESC_INT;
                case "byte" -> DESC_BYTE;
                case "char" -> DESC_CHAR;
                case "short" -> DESC_SHORT;
                case "long" -> DESC_LONG;
                case "boolean" -> DESC_BOOL;
                case "float" -> DESC_FLOAT;
                case "double" -> DESC_DOUBLE;
                case "void" -> DESC_VOID;
                default -> throw new AssertionError("Unknown primitive: " + t);
            };
        }
        if (t.isArray()) return new JavaDataDescriptor("[" + fromClass(t.getComponentType()).value);
        return fromJVMName(JavaInternalName.fromClass(t));
    }

    private char sortChar() {
        if (value.isEmpty()) throw new IllegalStateException("JavaDataDescriptor: empty descriptor");
        return value.charAt(0);
    }

    public boolean isWide() {
        return switch (sortChar()) {
            case 'D', 'J' -> true;
            default -> false;
        };
    }

    public int slotWidth() {
        return isWide() ? 2 : 1;
    }

    public String unboxMethodName() {
        return switch (sortChar()) {
            case 'Z' -> "booleanValue";
            case 'B' -> "byteValue";
            case 'C' -> "charValue";
            case 'S' -> "shortValue";
            case 'I' -> "intValue";
            case 'J' -> "longValue";
            case 'F' -> "floatValue";
            case 'D' -> "doubleValue";
            default -> throw new IllegalStateException("unboxMethodName: " + value + " is not a primitive descriptor");
        };
    }

    public boolean isReference() {
        return switch (sortChar()) {
            case 'L', '[' -> true;
            default -> false;
        };
    }

    public boolean isObject() {
        return sortChar() == 'L';
    }

    public JavaInternalName internalName() {
        if (!isObject()) {
            throw new IllegalStateException("JavaDataDescriptor: not an object descriptor: " + value);
        }
        return JavaInternalName.of(value.substring(1, value.length() - 1));
    }

    public int loadOpcode() {
        return switch (sortChar()) {
            case 'D' -> Opcodes.DLOAD;
            case 'J' -> Opcodes.LLOAD;
            case 'F' -> Opcodes.FLOAD;
            case 'I', 'Z', 'B', 'S', 'C' -> Opcodes.ILOAD;
            case 'L', '[' -> Opcodes.ALOAD;
            default -> throw new IllegalStateException("JavaDataDescriptor: no load opcode for (" + value + ")");
        };
    }

    public int storeOpcode() {
        return switch (sortChar()) {
            case 'D' -> Opcodes.DSTORE;
            case 'J' -> Opcodes.LSTORE;
            case 'F' -> Opcodes.FSTORE;
            case 'I', 'Z', 'B', 'S', 'C' -> Opcodes.ISTORE;
            case 'L', '[' -> Opcodes.ASTORE;
            default -> throw new IllegalStateException("JavaDataDescriptor: no store opcode for (" + value + ")");
        };
    }

    public JavaDataDescriptor arrayOf() {
        return new JavaDataDescriptor("[" + value);
    }

    public int arrayLoadOpcode() {
        return switch (sortChar()) {
            case 'D' -> Opcodes.DALOAD;
            case 'J' -> Opcodes.LALOAD;
            case 'F' -> Opcodes.FALOAD;
            case 'I' -> Opcodes.IALOAD;
            case 'Z', 'B' -> Opcodes.BALOAD;
            case 'S' -> Opcodes.SALOAD;
            case 'C' -> Opcodes.CALOAD;
            case 'L', '[' -> Opcodes.AALOAD;
            default -> throw new IllegalStateException("JavaDataDescriptor: no array load opcode for (" + value + ")");
        };
    }

    public int arrayStoreOpcode() {
        return switch (sortChar()) {
            case 'D' -> Opcodes.DASTORE;
            case 'J' -> Opcodes.LASTORE;
            case 'F' -> Opcodes.FASTORE;
            case 'I' -> Opcodes.IASTORE;
            case 'Z', 'B' -> Opcodes.BASTORE;
            case 'S' -> Opcodes.SASTORE;
            case 'C' -> Opcodes.CASTORE;
            case 'L', '[' -> Opcodes.AASTORE;
            default -> throw new IllegalStateException("JavaDataDescriptor: no array store opcode for (" + value + ")");
        };
    }

    AbstractInsnNode arrayNewInsn() {
        return switch (sortChar()) {
            case 'D' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_DOUBLE);
            case 'J' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_LONG);
            case 'F' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_FLOAT);
            case 'I' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_INT);
            case 'Z' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_BOOLEAN);
            case 'B' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_BYTE);
            case 'S' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_SHORT);
            case 'C' -> new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_CHAR);
            case 'L' -> new TypeInsnNode(Opcodes.ANEWARRAY, value.substring(1, value.length() - 1));
            case '[' -> new TypeInsnNode(Opcodes.ANEWARRAY, value);
            default -> throw new IllegalStateException("JavaDataDescriptor: no array creation for (" + value + ")");
        };
    }

    char storageTag() {
        return switch (sortChar()) {
            case 'D', 'J', 'F', 'I', 'S', 'B', 'Z', 'C' -> sortChar();
            case 'L' -> {
                if (!equals(JvmConstants.DESC_OBJECT)) {
                    throw new IllegalStateException(
                            "JavaDataDescriptor: reference slot storage must be Object (" + value + ")");
                }
                yield 'L';
            }
            default -> throw new IllegalStateException("JavaDataDescriptor: not a slot storage kind (" + value + ")");
        };
    }

    public static JavaDataDescriptor fromStorageTag(char tag) {
        return switch (tag) {
            case 'D' -> DESC_DOUBLE;
            case 'J' -> DESC_LONG;
            case 'F' -> DESC_FLOAT;
            case 'I' -> DESC_INT;
            case 'S' -> DESC_SHORT;
            case 'B' -> DESC_BYTE;
            case 'Z' -> DESC_BOOL;
            case 'C' -> DESC_CHAR;
            case 'L' -> JvmConstants.DESC_OBJECT;
            default -> throw new IllegalArgumentException("JavaDataDescriptor: unknown slot storage tag " + tag);
        };
    }

    public int packedWidth() {
        return switch (sortChar()) {
            case 'D', 'J' -> 8;
            case 'F', 'I' -> 4;
            case 'S' -> 2;
            case 'B', 'Z' -> 1;
            default -> throw new IllegalStateException("JavaDataDescriptor: not a packable primitive (" + value + ")");
        };
    }

    void packedPut(ByteBuffer buffer, Object boxed) {
        switch (sortChar()) {
            case 'D' -> buffer.putDouble(MustCast.mustCast(Number.class, boxed).doubleValue());
            case 'J' -> buffer.putLong(MustCast.mustCast(Number.class, boxed).longValue());
            case 'F' -> buffer.putFloat(MustCast.mustCast(Number.class, boxed).floatValue());
            case 'I' -> buffer.putInt(MustCast.mustCast(Number.class, boxed).intValue());
            case 'S' -> buffer.putShort(MustCast.mustCast(Number.class, boxed).shortValue());
            case 'B' -> buffer.put(MustCast.mustCast(Number.class, boxed).byteValue());
            case 'Z' -> buffer.put(MustCast.mustCast(Boolean.class, boxed) ? (byte) 1 : (byte) 0);
            default -> throw new IllegalStateException("JavaDataDescriptor: not a packable primitive (" + value + ")");
        }
    }

    Object packedGet(ByteBuffer buffer) {
        return switch (sortChar()) {
            case 'D' -> Double.valueOf(buffer.getDouble());
            case 'J' -> Long.valueOf(buffer.getLong());
            case 'F' -> Float.valueOf(buffer.getFloat());
            case 'I' -> Integer.valueOf(buffer.getInt());
            case 'S' -> Short.valueOf(buffer.getShort());
            case 'B' -> Byte.valueOf(buffer.get());
            case 'Z' -> Boolean.valueOf(buffer.get() != 0);
            default -> throw new IllegalStateException("JavaDataDescriptor: not a packable primitive (" + value + ")");
        };
    }

    void packedPutAll(ByteBuffer buffer, Object array) {
        switch (sortChar()) {
            case 'D' -> buffer.asDoubleBuffer().put(MustCast.mustCast(double[].class, array));
            case 'J' -> buffer.asLongBuffer().put(MustCast.mustCast(long[].class, array));
            case 'F' -> buffer.asFloatBuffer().put(MustCast.mustCast(float[].class, array));
            case 'I' -> buffer.asIntBuffer().put(MustCast.mustCast(int[].class, array));
            case 'S' -> buffer.asShortBuffer().put(MustCast.mustCast(short[].class, array));
            case 'B' -> buffer.put(MustCast.mustCast(byte[].class, array));
            case 'Z' -> {
                for (var value : MustCast.mustCast(boolean[].class, array)) buffer.put(value ? (byte) 1 : (byte) 0);
            }
            default -> throw new IllegalStateException("JavaDataDescriptor: not a packable primitive (" + value + ")");
        }
    }

    Object packedGetAll(ByteBuffer buffer, int count) {
        return switch (sortChar()) {
            case 'D' -> {
                var out = new double[count];
                buffer.asDoubleBuffer().get(out);
                yield out;
            }
            case 'J' -> {
                var out = new long[count];
                buffer.asLongBuffer().get(out);
                yield out;
            }
            case 'F' -> {
                var out = new float[count];
                buffer.asFloatBuffer().get(out);
                yield out;
            }
            case 'I' -> {
                var out = new int[count];
                buffer.asIntBuffer().get(out);
                yield out;
            }
            case 'S' -> {
                var out = new short[count];
                buffer.asShortBuffer().get(out);
                yield out;
            }
            case 'B' -> {
                var out = new byte[count];
                buffer.get(out);
                yield out;
            }
            case 'Z' -> {
                var out = new boolean[count];
                for (int i = 0; i < count; i++) out[i] = buffer.get() != 0;
                yield out;
            }
            default -> throw new IllegalStateException("JavaDataDescriptor: not a packable primitive (" + value + ")");
        };
    }

    private static final JavaInternalName DOUBLE_NAME = JavaInternalName.fromClass(Double.class);
    private static final JavaInternalName FLOAT_NAME = JavaInternalName.fromClass(Float.class);

    void longBitsEncode(TList<AbstractInsnNode> out) {
        switch (sortChar()) {
            case 'J' -> {}
            case 'D' ->
                out.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC, DOUBLE_NAME.value(), "doubleToRawLongBits", "(D)J", false));
            case 'F' -> {
                out.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC, FLOAT_NAME.value(), "floatToRawIntBits", "(F)I", false));
                out.add(new InsnNode(Opcodes.I2L));
            }
            case 'I', 'Z', 'B', 'S', 'C' -> out.add(new InsnNode(Opcodes.I2L));
            default -> throw new IllegalStateException("JavaDataDescriptor: not a primitive (" + value + ")");
        }
    }

    void longBitsDecode(TList<AbstractInsnNode> out) {
        switch (sortChar()) {
            case 'J' -> {}
            case 'D' ->
                out.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC, DOUBLE_NAME.value(), "longBitsToDouble", "(J)D", false));
            case 'F' -> {
                out.add(new InsnNode(Opcodes.L2I));
                out.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FLOAT_NAME.value(), "intBitsToFloat", "(I)F", false));
            }
            case 'I', 'Z', 'B', 'S', 'C' -> out.add(new InsnNode(Opcodes.L2I));
            default -> throw new IllegalStateException("JavaDataDescriptor: not a primitive (" + value + ")");
        }
    }

    public int returnOpcode() {
        return switch (sortChar()) {
            case 'V' -> Opcodes.RETURN;
            case 'D' -> Opcodes.DRETURN;
            case 'J' -> Opcodes.LRETURN;
            case 'F' -> Opcodes.FRETURN;
            case 'I', 'Z', 'B', 'S', 'C' -> Opcodes.IRETURN;
            case 'L', '[' -> Opcodes.ARETURN;
            default -> throw new IllegalStateException("JavaDataDescriptor: no return opcode for (" + value + ")");
        };
    }

    @Override
    public String toString() {
        return value;
    }
}
