package compilerxyz.main.gen;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1068L, identityId = 4068L)
public interface AspectDynamic extends Aspect {
    JavaDataDescriptor aspectDynamicJvmClass(ExprContext xx);
}
