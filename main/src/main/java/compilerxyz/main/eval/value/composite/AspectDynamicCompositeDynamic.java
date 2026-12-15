package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.gen.AspectDynamic;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record AspectDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectDynamic {
    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        var klass = CompositeClassEmitter.getOrEmit(xx, type.slotSort(xx).sortedTypes());
        return JavaDataDescriptor.fromInternalName(
                JavaInternalName.of(klass.getName().replace('.', '/')));
    }

    @Override
    public Value aspectDynamicValue(ExprContext xx, Type valueType, ValueDynamicSource source) {
        return new ValueCompositeDynamic(valueType, new CompositeSource.Whole(source));
    }

    @Override
    public Opt<ValueDynamicSource> aspectDynamicSource(ExprContext xx, Value value) {
        return switch (MustCast.mustCast(ValueCompositeDynamic.class, value).source()) {
            case CompositeSource.Parts compositeSource -> Opt.none();
            case CompositeSource.Whole compositeSource -> Opt.some(compositeSource.source());
        };
    }
}
