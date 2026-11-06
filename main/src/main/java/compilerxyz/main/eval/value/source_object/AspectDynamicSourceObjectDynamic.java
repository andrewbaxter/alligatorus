package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.gen.AspectDynamic;

public record AspectDynamicSourceObjectDynamic(TypeSourceObjectDynamic type) implements AspectDynamic {

    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        return JavaDataDescriptor.fromInternalName(JavaInternalName.of(type.internalName()));
    }
}
