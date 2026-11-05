package compilerxyz.main.eval.value.expr;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectLiftStagedExprCell implements AspectLift {
    public static final AspectLiftStagedExprCell INSTANCE = new AspectLiftStagedExprCell();

    private AspectLiftStagedExprCell() {}

    @Override
    public EResult<Value> aspectLiftLift(ExprContext xx, QExprId loc, Object externalHostValue) {
        return EResult.ok(
                MustCast.mustCast(StagedExprCell.class, externalHostValue).value());
    }
}
