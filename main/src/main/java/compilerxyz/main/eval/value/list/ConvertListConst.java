package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenLists;
import compilerxyz.prelude.util.MustCast;

public record ConvertListConst<T extends Type>(TypeListConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        return ConstHost.loadExternal(
                xx,
                loc,
                cv,
                GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, type.elementType)),
                new ExternalHost.Data(
                        MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                                .data()));
    }
}
