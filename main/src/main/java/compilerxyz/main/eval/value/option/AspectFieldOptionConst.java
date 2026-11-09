package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenOptions;

public record AspectFieldOptionConst<T extends Type>(TypeOptionConst<T> type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var dynRes = new ConvertOptionConst<>(type).convertToDynamic(xx, loc, self);
        if (dynRes.hasErrors()) return dynRes.reerr();
        var fieldRes =
                GenAspectField.get(xx, loc, GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, type.elementType)));
        if (fieldRes.hasErrors()) return fieldRes.reerr();
        return fieldRes.requireValue("TypeOptionConst::field AspectField")
                .aspectFieldField(xx, loc, dynRes.requireValue("TypeOptionConst::field self"), key);
    }
}
