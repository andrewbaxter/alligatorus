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
        var dynRes = new ConvertArrayConst<>(type).convertToDynamic(xx, loc, self);
        if (dynRes.hasErrors()) return dynRes.reerr();
        return new AspectFieldArrayDynamic<>(new TypeArrayDynamic<>(TypeForms.dynamicForm(xx, type.elementType)))
                .aspectFieldField(xx, loc, dynRes.requireValue("TypeArrayConst::field self"), key);
    }
}
