package compilerxyz.main.gen;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1121L, identityId = 4121L)
public interface AspectDynamicDependency extends Aspect {
    Code aspectDynamicDependencyCode(ExprContext xx, QExprId loc);
}
