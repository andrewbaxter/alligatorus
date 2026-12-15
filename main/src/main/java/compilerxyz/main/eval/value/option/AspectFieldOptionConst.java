package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenOptions;
import compilerxyz.prelude.util.TList;

public record AspectFieldOptionConst<T extends Type>(TypeOptionConst<T> type) implements AspectField {
    private static final ConstKey VALUE = new ConstKey.Str("value");

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var erb = new Erb(loc);
        var unionConst = new AspectUnionConstOptionConst<>(type);
        if (key.equals(VALUE) && unionConst.optionConstIsSome(xx, self.value().optUnwrap())) {
            var payloadOpt = erb.mustEr(
                    unionConst.aspectUnionConstPayload(xx, loc, self.value().optUnwrap()));
            if (payloadOpt.optIsNone()) return erb.failed();
            var payload = payloadOpt.optUnwrap();
            var codeOpt = erb.mustEr(xx.target.targetSeq(loc, TList.<Code>of(self.code(), payload.code())));
            if (codeOpt.optIsNone()) return erb.failed();
            return EResult.ok(new CodeValue(codeOpt.optUnwrap(), payload.outcome()));
        }
        var dynOpt = erb.mustEr(new ConvertOptionConst<>(type).convertToDynamic(xx, loc, self));
        if (dynOpt.optIsNone()) return erb.failed();
        var fieldOpt = erb.mustEr(
                GenAspectField.get(xx, loc, GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, type.elementType))));
        if (fieldOpt.optIsNone()) return erb.failed();
        return fieldOpt.optUnwrap().aspectFieldField(xx, loc, dynOpt.optUnwrap(), key);
    }
}
