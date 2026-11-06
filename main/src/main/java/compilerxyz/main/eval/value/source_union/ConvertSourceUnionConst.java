package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.prelude.util.MustCast;

public record ConvertSourceUnionConst(TypeSourceUnionConst type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var data = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        return ConstHost.loadExternal(xx, loc, cv, type.union, new ExternalHost.Data(data));
    }
}
