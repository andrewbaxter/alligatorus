package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectField;

public record AspectFieldEResultConst<T extends Type>(TypeEResultConst<T> type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var dynRes = new ConvertEResultConst<>(type).convertToDynamic(xx, loc, self);
        if (dynRes.hasErrors()) return dynRes.reerr();
        return new AspectFieldEResultDynamic<>(new TypeEResultDynamic<>(TypeForms.dynamicForm(xx, type.elementType)))
                .aspectFieldField(xx, loc, dynRes.requireValue("TypeEResultConst::field self"), key);
    }
}
