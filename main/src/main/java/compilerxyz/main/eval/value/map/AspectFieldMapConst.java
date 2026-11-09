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
        var dynRes = new ConvertMapConst<>(type).convertToDynamic(xx, loc, self);
        if (dynRes.hasErrors()) return dynRes.reerr();
        return new AspectFieldMapDynamic<>(new TypeMapDynamic<>(
                        TypeForms.dynamicForm(xx, type.keyType), TypeForms.dynamicForm(xx, type.valueType)))
                .aspectFieldField(xx, loc, dynRes.requireValue("TypeMapConst::field self"), key);
    }
}
