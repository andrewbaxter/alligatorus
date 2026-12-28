package compilerxyz.main.gen;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;

@BuiltinFull(uniqueId = 1129L, identityId = 4131L)
@BuiltinPath("eval.aspect_place")
public interface AspectPlace extends Aspect {
    EResult<Code> aspectPlaceRelease(ExprContext xx, QExprId loc, CodeValue cv);
}
