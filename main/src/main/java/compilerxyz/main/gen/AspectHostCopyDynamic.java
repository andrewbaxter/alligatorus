package compilerxyz.main.gen;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1119L, identityId = 4119L)
public interface AspectHostCopyDynamic extends Aspect {
    EResult<CodeValue> aspectHostCopyDynamicCopy(ExprContext xx, QExprId loc, CodeValue host);
}
