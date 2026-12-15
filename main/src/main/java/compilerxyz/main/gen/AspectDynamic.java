package compilerxyz.main.gen;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 1068L, identityId = 4068L)
public interface AspectDynamic extends Aspect {
    JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx);

    Value aspectDynamicValue(ExprContext xx, Type type, ValueDynamicSource source);

    Opt<ValueDynamicSource> aspectDynamicSource(ExprContext xx, Value value);
}
