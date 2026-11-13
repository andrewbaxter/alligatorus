package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;

public record ConvertArrayConst<T extends Type>(TypeArrayConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return ConstHost.loadData(xx, loc, cv, new TypeArrayDynamic<>(TypeForms.dynamicForm(xx, type.elementType)));
    }
}
