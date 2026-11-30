package compilerxyz.main.gen;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1124L, identityId = 4124L)
public interface AspectGraftDynamic extends Aspect {
    EResult<CodeValue> aspectGraftDynamicCodeValue(ExprContext xx, QExprId loc, CodeValue graft);
}
