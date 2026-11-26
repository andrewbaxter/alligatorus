package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectField;

public record AspectFieldArrayConst<T extends Type>(TypeArrayConst<T> type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        return switch (new ConvertArrayConst<>(type).convertToDynamic(xx, loc, self)) {
            case EResult.Ok<CodeValue> result ->
                new AspectFieldArrayDynamic<>(new TypeArrayDynamic<>(TypeForms.dynamicForm(xx, type.elementType)))
                        .aspectFieldField(xx, loc, result.value(), key);
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }
}
