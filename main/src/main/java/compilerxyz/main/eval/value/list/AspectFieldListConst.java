package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenLists;

public record AspectFieldListConst<T extends Type>(TypeListConst<T> type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var erb = new Erb(loc);
        var dynamic = GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, type.elementType));
        var shared =
                GenAspectDynamicBoxed.getMaybe(xx, dynamic.elementType).optIsSome() && dynamic.fieldIsReading(xx, key);
        var dynOpt = erb.mustEr(
                shared
                        ? new ConvertListConst<>(type).convertToDynamicShared(xx, loc, self)
                        : type.dynamicCv(xx, loc, self));
        if (dynOpt.optIsNone()) return erb.failed();
        var fieldOpt = erb.mustEr(GenAspectField.get(xx, loc, dynamic));
        if (fieldOpt.optIsNone()) return erb.failed();
        return fieldOpt.optUnwrap().aspectFieldField(xx, loc, dynOpt.optUnwrap(), key);
    }
}
