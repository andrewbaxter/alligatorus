package compilerxyz.main.eval.dynamic;

import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 6402L)
public record JavaInternalName(String value) {

    public static JavaInternalName of(String value) {
        return new JavaInternalName(value);
    }

    public static JavaInternalName fromClass(Class<?> klass) {
        return new JavaInternalName(klass.getName().replace('.', '/'));
    }

    @Override
    public String toString() {
        return value;
    }
}
