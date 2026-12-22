package compilerxyz.main.gen;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1126L, identityId = 4126L)
public interface AspectConstKey extends Aspect {
    EResult<ConstKey> aspectConstKeyGet(ExprContext xx, QExprId loc, Value value);
}
