package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenOptions;
import compilerxyz.prelude.util.MustCast;

public record ConvertOptionConst<T extends Type>(TypeOptionConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        return ConstHost.loadExternal(
                xx,
                loc,
                cv,
                GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, type.elementType)),
                new ExternalHost.Data(
                        MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                                .data()));
    }
}
