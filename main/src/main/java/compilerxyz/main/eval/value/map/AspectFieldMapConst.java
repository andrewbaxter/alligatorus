package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectField;

public record AspectFieldMapConst<K extends Type, V extends Type>(TypeMapConst<K, V> type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        return switch (new ConvertMapConst<>(type).convertToDynamic(xx, loc, self)) {
            case EResult.Ok<CodeValue> ok ->
                new AspectFieldMapDynamic<>(new TypeMapDynamic<>(
                                TypeForms.dynamicForm(xx, type.keyType), TypeForms.dynamicForm(xx, type.valueType)))
                        .aspectFieldField(xx, loc, ok.value(), key);
            case EResult.Failed<CodeValue> f -> f.failedReerr();
        };
    }
}
