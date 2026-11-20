package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TSet;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

public final class JavaClassPool {
    private sealed interface Entry {
        record Utf8(String value) implements Entry {}

        record ClassRef(String name) implements Entry {}

        record Str(String value) implements Entry {}

        record IntConst(int value) implements Entry {}

        record FloatConst(int bits) implements Entry {}

        record LongConst(long value) implements Entry {}

        record DoubleConst(long bits) implements Entry {}

        record NameType(String name, String desc) implements Entry {}

        record Member(int tag, String owner, String name, String desc) implements Entry {}

        record HandleRef(Handle handle) implements Entry {}

        record MethodTypeRef(String desc) implements Entry {}

        record Dynamic(int tag, String name, String desc, Handle bootstrap, TList<Object> args) implements Entry {}
    }

    private static final int TAG_FIELD = 9;
    private static final int TAG_METHOD = 10;
    private static final int TAG_INTERFACE_METHOD = 11;
    private static final int TAG_DYNAMIC = 17;
    private static final int TAG_INVOKE_DYNAMIC = 18;

    private final TSet<Entry> entries = new TSet<>();
    private int size;

    public int size() {
        return size;
    }

    int missing(TList<JavaClassPool> demands) {
        var seen = new TSet<Entry>();
        int out = 0;
        for (var demand : demands) {
            for (var e : demand.entries) {
                if (!entries.contains(e) && seen.add(e)) out += weight(e);
            }
        }
        return out;
    }

    private JavaClassPool() {}

    JavaClassPool(JavaInternalName name, JavaInternalName superName, TList<JavaInternalName> interfaces) {
        classRef(name.value());
        classRef(superName.value());
        for (var iface : interfaces) classRef(iface.value());
    }

    void addAll(JavaClassPool other) {
        for (var e : other.entries) add(e);
    }

    static JavaClassPool ofField(String name, String desc) {
        var pool = new JavaClassPool();
        pool.utf8(name);
        pool.utf8(desc);
        return pool;
    }

    static JavaClassPool ofClassRefs(TList<JavaInternalName> names) {
        var pool = new JavaClassPool();
        for (var name : names) pool.classRef(name.value());
        return pool;
    }

    static JavaClassPool ofPermittedSubclass(JavaInternalName name) {
        var pool = new JavaClassPool();
        pool.utf8("PermittedSubclasses");
        pool.classRef(name.value());
        return pool;
    }

    static JavaClassPool ofMethod(String name, JavaMethodDescriptor desc, MethodNode node) {
        var pool = new JavaClassPool();
        pool.utf8(name);
        pool.utf8(desc.value());
        pool.utf8("Code");
        pool.utf8("StackMapTable");
        pool.utf8("LineNumberTable");
        pool.classRef(JvmConstants.INTNAME_OBJECT.value());
        pool.classRef(JavaInternalName.fromClass(Throwable.class).value());
        pool.methodTypes(desc.value());
        for (var insn : node.instructions) {
            switch (insn) {
                case LdcInsnNode l -> pool.constant(l.cst);
                case FieldInsnNode f -> {
                    pool.member(TAG_FIELD, f.owner, f.name, f.desc);
                    pool.valueType(Type.getType(f.desc));
                }
                case MethodInsnNode m -> {
                    pool.member(m.itf ? TAG_INTERFACE_METHOD : TAG_METHOD, m.owner, m.name, m.desc);
                    pool.methodTypes(m.desc);
                }
                case TypeInsnNode t -> {
                    pool.classRef(t.desc);
                    pool.valueType(Type.getObjectType(t.desc));
                    if (t.getOpcode() == Opcodes.ANEWARRAY) {
                        pool.valueType(
                                Type.getType("[" + Type.getObjectType(t.desc).getDescriptor()));
                    }
                }
                case MultiANewArrayInsnNode m -> {
                    pool.classRef(m.desc);
                    pool.valueType(Type.getType(m.desc));
                }
                case InvokeDynamicInsnNode i -> {
                    pool.dynamic(TAG_INVOKE_DYNAMIC, i.name, i.desc, i.bsm, i.bsmArgs);
                    pool.methodTypes(i.desc);
                }
                case IntInsnNode n -> {
                    if (n.getOpcode() == Opcodes.NEWARRAY) {
                        pool.valueType(Type.getType(
                                switch (n.operand) {
                                    case Opcodes.T_BOOLEAN -> "[Z";
                                    case Opcodes.T_CHAR -> "[C";
                                    case Opcodes.T_FLOAT -> "[F";
                                    case Opcodes.T_DOUBLE -> "[D";
                                    case Opcodes.T_BYTE -> "[B";
                                    case Opcodes.T_SHORT -> "[S";
                                    case Opcodes.T_INT -> "[I";
                                    case Opcodes.T_LONG -> "[J";
                                    default -> throw new IllegalStateException("newarray operand " + n.operand);
                                }));
                    }
                }
                default -> {}
            }
        }
        for (var tcb : node.tryCatchBlocks) {
            if (tcb.type != null) pool.classRef(tcb.type);
        }
        return pool;
    }

    private static int weight(Entry e) {
        return switch (e) {
            case Entry.LongConst l -> 2;
            case Entry.DoubleConst d -> 2;
            case Entry.Utf8 u -> 1;
            case Entry.ClassRef c -> 1;
            case Entry.Str s -> 1;
            case Entry.IntConst i -> 1;
            case Entry.FloatConst f -> 1;
            case Entry.NameType n -> 1;
            case Entry.Member m -> 1;
            case Entry.HandleRef h -> 1;
            case Entry.MethodTypeRef m -> 1;
            case Entry.Dynamic d -> 1;
        };
    }

    private void add(Entry e) {
        if (entries.add(e)) size += weight(e);
    }

    private void utf8(String value) {
        add(new Entry.Utf8(value));
    }

    private void classRef(String internalName) {
        add(new Entry.ClassRef(internalName));
        utf8(internalName);
    }

    private void nameType(String name, String desc) {
        add(new Entry.NameType(name, desc));
        utf8(name);
        utf8(desc);
    }

    private void member(int tag, String owner, String name, String desc) {
        add(new Entry.Member(tag, owner, name, desc));
        classRef(owner);
        nameType(name, desc);
    }

    private void handle(Handle h) {
        add(new Entry.HandleRef(h));
        int tag = h.getTag() <= Opcodes.H_PUTSTATIC ? TAG_FIELD : h.isInterface() ? TAG_INTERFACE_METHOD : TAG_METHOD;
        member(tag, h.getOwner(), h.getName(), h.getDesc());
    }

    private void dynamic(int tag, String name, String desc, Handle bootstrap, Object[] args) {
        add(new Entry.Dynamic(tag, name, desc, bootstrap, TList.of(args)));
        nameType(name, desc);
        utf8("BootstrapMethods");
        handle(bootstrap);
        for (var arg : args) constant(arg);
    }

    private void constant(Object value) {
        switch (value) {
            case Integer i -> add(new Entry.IntConst(i));
            case Float f -> add(new Entry.FloatConst(Float.floatToRawIntBits(f)));
            case Long l -> add(new Entry.LongConst(l));
            case Double d -> add(new Entry.DoubleConst(Double.doubleToRawLongBits(d)));
            case String s -> {
                add(new Entry.Str(s));
                utf8(s);
                valueType(Type.getType(String.class));
            }
            case Type t -> {
                if (t.getSort() == Type.METHOD) {
                    add(new Entry.MethodTypeRef(t.getDescriptor()));
                    utf8(t.getDescriptor());
                    methodTypes(t.getDescriptor());
                } else {
                    classRef(t.getSort() == Type.OBJECT ? t.getInternalName() : t.getDescriptor());
                    valueType(Type.getType(Class.class));
                }
            }
            case Handle h -> {
                handle(h);
                valueType(Type.getType(java.lang.invoke.MethodHandle.class));
            }
            case ConstantDynamic c -> {
                var args = new Object[c.getBootstrapMethodArgumentCount()];
                for (int i = 0; i < args.length; i++) args[i] = c.getBootstrapMethodArgument(i);
                dynamic(TAG_DYNAMIC, c.getName(), c.getDescriptor(), c.getBootstrapMethod(), args);
                valueType(Type.getType(c.getDescriptor()));
            }
            default ->
                throw new IllegalStateException(
                        "unpooled constant " + value.getClass().getName());
        }
    }

    private void methodTypes(String desc) {
        var type = Type.getMethodType(desc);
        for (var arg : type.getArgumentTypes()) valueType(arg);
        valueType(type.getReturnType());
    }

    private void valueType(Type type) {
        switch (type.getSort()) {
            case Type.OBJECT -> classRef(type.getInternalName());
            case Type.ARRAY -> {
                var descriptor = type.getDescriptor();
                for (int d = 0; d < type.getDimensions(); d++) {
                    classRef(descriptor.substring(d));
                    classRef(descriptor.substring(0, d + 1) + JvmConstants.DESC_OBJECT.value());
                }
                valueType(type.getElementType());
            }
            default -> {}
        }
    }
}
