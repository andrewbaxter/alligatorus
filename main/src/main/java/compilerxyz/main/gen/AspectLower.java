package compilerxyz.main.gen;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1125L, identityId = 4125L)
public interface AspectLower extends Aspect {
    EResult<CodeValue> aspectLowerLower(ExprContext xx, QExprId loc, Value value);
}
