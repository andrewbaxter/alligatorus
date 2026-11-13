package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;

public record ConvertMapConst<K extends Type, V extends Type>(TypeMapConst<K, V> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return ConstHost.loadData(
                xx,
                loc,
                cv,
                new TypeMapDynamic<>(
                        TypeForms.dynamicForm(xx, type.keyType), TypeForms.dynamicForm(xx, type.valueType)));
    }
}
