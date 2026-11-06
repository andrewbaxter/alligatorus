package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Type;

public record JavaMethodDescriptor(String value) {
    public static final JavaMethodDescriptor VOID_NOARGS = new JavaMethodDescriptor("()V");

    public static JavaMethodDescriptor fromParts(
            JavaDataDescriptor returnDescriptor, TList<JavaDataDescriptor> argDescriptors) {
        var b = new StringBuilder("(");
        for (var d : argDescriptors) b.append(d.value());
        b.append(')').append(returnDescriptor.value());
        return new JavaMethodDescriptor(b.toString());
    }

    public static JavaMethodDescriptor fromConstructorParts(TList<JavaDataDescriptor> argDescriptors) {
        return fromParts(JavaDataDescriptor.DESC_VOID, argDescriptors);
    }

    public static JavaMethodDescriptor fromParts(
            JavaDataDescriptor returnDescriptor, JavaDataDescriptor... argDescriptors) {
        return fromParts(returnDescriptor, TList.of(argDescriptors));
    }

    public JavaDataDescriptor returnDescriptor() {
        return new JavaDataDescriptor(value.substring(value.indexOf(')') + 1));
    }

    public TList<JavaDataDescriptor> argumentDescriptors() {
        var out = new TList<JavaDataDescriptor>();
        for (var t : Type.getArgumentTypes(value)) out.add(new JavaDataDescriptor(t.getDescriptor()));
        return out;
    }

    @Override
    public String toString() {
        return value;
    }
}
