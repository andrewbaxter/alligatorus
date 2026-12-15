package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectDiscard;

public final class AspectDiscardEResult implements AspectDiscard {
    public static final AspectDiscardEResult INSTANCE = new AspectDiscardEResult();

    private AspectDiscardEResult() {}

    @Override
    public EResult<Code> aspectDiscardDiscard(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.err(loc, "An eresult is discarded: match it (ok, errs, mixed)");
    }
}
