package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectDynamic;

public record AspectDynamicFixed(JavaDataDescriptor descriptor) implements AspectDynamic {

    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        return descriptor;
    }
}
