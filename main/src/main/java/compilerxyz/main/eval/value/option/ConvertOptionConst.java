package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.GenOptions;

public record ConvertOptionConst<T extends Type>(TypeOptionConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return ConstHost.loadData(
                xx, loc, cv, GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, type.elementType)));
    }
}
