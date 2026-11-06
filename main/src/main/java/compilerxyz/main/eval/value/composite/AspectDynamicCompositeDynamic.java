package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.gen.AspectDynamic;

public record AspectDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectDynamic {
    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        var klass = CompositeClassEmitter.getOrEmit(xx, type.slotSort(xx).sortedTypes());
        return JavaDataDescriptor.fromInternalName(
                JavaInternalName.of(klass.getName().replace('.', '/')));
    }
}
