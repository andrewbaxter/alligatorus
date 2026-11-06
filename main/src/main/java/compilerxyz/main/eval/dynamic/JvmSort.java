package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.GenAspectDynamic;
import org.objectweb.asm.Type;

public final class JvmSort {
    private JvmSort() {}

    public static JavaDataDescriptor descriptor(ExprContext xx, compilerxyz.main.eval.Type type) {
        var dynamic = GenAspectDynamic.getMaybe(xx, TypeForms.registerForm(xx, type));
        if (dynamic.optIsNone()) {
            throw new IllegalStateException(
                    "JvmSort::descriptor: type " + type.typeDesc() + " has no runtime form on the JVM target");
        }
        return dynamic.optUnwrap().aspectDynamicJvmClass(xx);
    }

    public static Class<?> hostClass(JavaDataDescriptor desc, ClassLoader loader) {
        var t = Type.getType(desc.value());
        return switch (t.getSort()) {
            case Type.INT -> int.class;
            case Type.LONG -> long.class;
            case Type.SHORT -> short.class;
            case Type.BYTE -> byte.class;
            case Type.FLOAT -> float.class;
            case Type.DOUBLE -> double.class;
            case Type.BOOLEAN -> boolean.class;
            case Type.CHAR -> char.class;
            case Type.ARRAY ->
                hostClass(new JavaDataDescriptor(t.getElementType().getDescriptor()), loader)
                        .arrayType();
            case Type.OBJECT -> {
                try {
                    yield Class.forName(t.getClassName(), false, loader);
                } catch (ClassNotFoundException e) {
                    throw new AssertionError("JvmSort::hostClass: " + t.getClassName() + " not loadable", e);
                }
            }
            default -> throw new IllegalStateException("JvmSort::hostClass: no host class for (" + desc + ")");
        };
    }
}
