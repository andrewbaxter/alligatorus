package compilerxyz.main.eval.value.expr;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectConsumeDynamic;

public record AspectConsumeDynamicExpr(TypeExpr type) implements AspectConsumeDynamic {

    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeExpr::toDynamic: CodeValue has no value");
        }
        if (DynUtil.sourceOf(cv.value().optUnwrap()).optIsNone()) {
            return EResult.err(loc, "TypeExpr::toDynamic: a constant expression has no runtime form");
        }
        return EResult.ok(cv);
    }
}
