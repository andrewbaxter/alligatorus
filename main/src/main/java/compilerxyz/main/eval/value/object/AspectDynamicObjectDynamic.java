package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectDynamic;

public record AspectDynamicObjectDynamic(TypeObjectDynamic type) implements AspectDynamic {

    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        return type.jvmClassDesc;
    }
}
