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

    JavaClassPool() {}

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
                case LdcInsnNode abstractInsnNode -> pool.constant(abstractInsnNode.cst);
                case FieldInsnNode abstractInsnNode -> {
                    pool.member(TAG_FIELD, abstractInsnNode.owner, abstractInsnNode.name, abstractInsnNode.desc);
                    pool.valueType(Type.getType(abstractInsnNode.desc));
                }
                case MethodInsnNode abstractInsnNode -> {
                    pool.member(
                            abstractInsnNode.itf ? TAG_INTERFACE_METHOD : TAG_METHOD,
                            abstractInsnNode.owner,
                            abstractInsnNode.name,
                            abstractInsnNode.desc);
                    pool.methodTypes(abstractInsnNode.desc);
                }
                case TypeInsnNode abstractInsnNode -> {
                    pool.classRef(abstractInsnNode.desc);
                    pool.valueType(Type.getObjectType(abstractInsnNode.desc));
                    if (abstractInsnNode.getOpcode() == Opcodes.ANEWARRAY) {
                        pool.valueType(Type.getType(
                                "[" + Type.getObjectType(abstractInsnNode.desc).getDescriptor()));
                    }
                }
                case MultiANewArrayInsnNode abstractInsnNode -> {
                    pool.classRef(abstractInsnNode.desc);
                    pool.valueType(Type.getType(abstractInsnNode.desc));
                }
                case InvokeDynamicInsnNode abstractInsnNode -> {
                    pool.dynamic(
                            TAG_INVOKE_DYNAMIC,
                            abstractInsnNode.name,
                            abstractInsnNode.desc,
                            abstractInsnNode.bsm,
                            abstractInsnNode.bsmArgs);
                    pool.methodTypes(abstractInsnNode.desc);
                }
                case IntInsnNode abstractInsnNode -> {
                    if (abstractInsnNode.getOpcode() == Opcodes.NEWARRAY) {
                        pool.valueType(Type.getType(
                                switch (abstractInsnNode.operand) {
                                    case Opcodes.T_BOOLEAN -> "[Z";
                                    case Opcodes.T_CHAR -> "[C";
                                    case Opcodes.T_FLOAT -> "[F";
                                    case Opcodes.T_DOUBLE -> "[D";
                                    case Opcodes.T_BYTE -> "[B";
                                    case Opcodes.T_SHORT -> "[S";
                                    case Opcodes.T_INT -> "[I";
                                    case Opcodes.T_LONG -> "[J";
                                    default ->
                                        throw new IllegalStateException("newarray operand " + abstractInsnNode.operand);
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
            case Entry.LongConst entry -> 2;
            case Entry.DoubleConst entry -> 2;
            case Entry.Utf8 entry -> 1;
            case Entry.ClassRef entry -> 1;
            case Entry.Str entry -> 1;
            case Entry.IntConst entry -> 1;
            case Entry.FloatConst entry -> 1;
            case Entry.NameType entry -> 1;
            case Entry.Member entry -> 1;
            case Entry.HandleRef entry -> 1;
            case Entry.MethodTypeRef entry -> 1;
            case Entry.Dynamic entry -> 1;
        };
    }

    private void add(Entry e) {
        if (entries.add(e)) size += weight(e);
    }

    void utf8(String value) {
        add(new Entry.Utf8(value));
    }

    void classRef(String internalName) {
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
            case Integer object -> add(new Entry.IntConst(object));
            case Float object -> add(new Entry.FloatConst(Float.floatToRawIntBits(object)));
            case Long object -> add(new Entry.LongConst(object));
            case Double object -> add(new Entry.DoubleConst(Double.doubleToRawLongBits(object)));
            case String object -> {
                add(new Entry.Str(object));
                utf8(object);
                valueType(Type.getType(String.class));
            }
            case Type object -> {
                if (object.getSort() == Type.METHOD) {
                    add(new Entry.MethodTypeRef(object.getDescriptor()));
                    utf8(object.getDescriptor());
                    methodTypes(object.getDescriptor());
                    valueType(Type.getType(java.lang.invoke.MethodType.class));
                } else {
                    classRef(object.getSort() == Type.OBJECT ? object.getInternalName() : object.getDescriptor());
                    valueType(Type.getType(Class.class));
                }
            }
            case Handle object -> {
                handle(object);
                valueType(Type.getType(java.lang.invoke.MethodHandle.class));
            }
            case ConstantDynamic object -> {
                var args = new Object[object.getBootstrapMethodArgumentCount()];
                for (int i = 0; i < args.length; i++) args[i] = object.getBootstrapMethodArgument(i);
                dynamic(TAG_DYNAMIC, object.getName(), object.getDescriptor(), object.getBootstrapMethod(), args);
                valueType(Type.getType(object.getDescriptor()));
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
