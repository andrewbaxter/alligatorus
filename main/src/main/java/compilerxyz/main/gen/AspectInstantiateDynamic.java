package compilerxyz.main.gen;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1123L, identityId = 4123L)
public interface AspectInstantiateDynamic extends Aspect {
    EResult<CodeValue> aspectInstantiateDynamicInstantiate(ExprContext xx, QExprId loc, CodeValue cv);
}
