package compilerxyz.main.gen;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1128L, identityId = 4128L)
public interface AspectUnionConst extends Aspect {
    int aspectUnionConstVariant(ExprContext xx, Value value);

    EResult<CodeValue> aspectUnionConstPayload(ExprContext xx, QExprId loc, Value value);
}
