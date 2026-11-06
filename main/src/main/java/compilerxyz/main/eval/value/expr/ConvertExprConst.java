package compilerxyz.main.eval.value.expr;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.ConstHost;

public record ConvertExprConst(TypeExprConst type) {

    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeExprConst::convertToDynamic: CodeValue has no value to stage");
        }
        return ConstHost.loadExternal(
                xx,
                loc,
                cv,
                new TypeExpr(),
                new ExternalHost.Staged(new StagedExprCell(cv.value().optUnwrap())));
    }
}
