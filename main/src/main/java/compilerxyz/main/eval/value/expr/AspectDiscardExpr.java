package compilerxyz.main.eval.value.expr;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectDiscard;

public final class AspectDiscardExpr implements AspectDiscard {
    public static final AspectDiscardExpr INSTANCE = new AspectDiscardExpr();

    private AspectDiscardExpr() {}

    @Override
    public EResult<Code> aspectDiscardDiscard(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.err(
                loc,
                "An expr is discarded: a statement expr is never evaluated (a lowered run-time expr embeds as a"
                        + " value); lower a constant stage to splice its code, or use the value");
    }
}
