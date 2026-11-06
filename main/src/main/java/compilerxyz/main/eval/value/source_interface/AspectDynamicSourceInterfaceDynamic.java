package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectDynamic;

public record AspectDynamicSourceInterfaceDynamic(TypeSourceInterfaceDynamic type) implements AspectDynamic {

    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        return JavaDataDescriptor.fromInternalName(type.cell().internalName());
    }
}
