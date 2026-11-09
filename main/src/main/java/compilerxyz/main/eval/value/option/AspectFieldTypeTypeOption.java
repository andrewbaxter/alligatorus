package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.empty.ValueEmpty;
import compilerxyz.main.gen.AspectField;
import compilerxyz.prelude.util.Pair;
import compilerxyz.prelude.util.TMap;

public record AspectFieldTypeTypeOption(OptionDynamic type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        ConstKey ck = key;
        var elementType = type.optionDynamicElementType();
        var ctor = TMap.<ConstKey, Type>ofEntries(
                        new Pair<>(
                                new ConstKey.Str("some"), new TypeOptionVariantConstructorDynamic(elementType, true)),
                        new Pair<>(
                                new ConstKey.Str("none"), new TypeOptionVariantConstructorDynamic(elementType, false)))
                .getOpt(ck);
        if (ctor.optIsNone()) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on " + type.typeDesc());
        }
        return EResult.ok(new CodeValue(self.code(), EvalOutcome.ofValue(new ValueEmpty(ctor.optUnwrap()))));
    }
}
