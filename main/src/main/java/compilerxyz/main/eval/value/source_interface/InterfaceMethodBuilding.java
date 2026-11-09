package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.Opt;

public final class InterfaceMethodBuilding {
    public static Type dynamicType() {
        return GenType.dynamicType();
    }

    public final ConstKey key;
    public final Type argType;
    public final Opt<Type> retType;
    public final JavaMethodDescriptor jvmDescriptor;

    public InterfaceMethodBuilding(ConstKey key, Type argType, Opt<Type> retType, JavaMethodDescriptor jvmDescriptor) {
        this.key = key;
        this.argType = argType;
        this.retType = retType;
        this.jvmDescriptor = jvmDescriptor;
    }
}
