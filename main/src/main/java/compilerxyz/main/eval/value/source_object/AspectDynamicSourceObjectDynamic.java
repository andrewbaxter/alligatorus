package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.gen.AspectDynamic;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record AspectDynamicSourceObjectDynamic(TypeSourceObjectDynamic type) implements AspectDynamic {

    @Override
    public JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx) {
        return JavaDataDescriptor.fromInternalName(JavaInternalName.of(type.internalName()));
    }

    @Override
    public Value aspectDynamicValue(ExprContext xx, Type type, ValueDynamicSource source) {
        return new ValueDynamic(source, type);
    }

    @Override
    public Opt<ValueDynamicSource> aspectDynamicSource(ExprContext xx, Value value) {
        return Opt.some(
                MustCast.mustCast(ValueDynamic.class, value.valueUnderlying()).source());
    }
}
