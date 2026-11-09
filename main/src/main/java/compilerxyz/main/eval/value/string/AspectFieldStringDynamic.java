package compilerxyz.main.eval.value.string;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectField;

public final class AspectFieldStringDynamic implements AspectField {
    public static final AspectFieldStringDynamic INSTANCE = new AspectFieldStringDynamic();

    private AspectFieldStringDynamic() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        var fieldTypeOpt = TypeStringDynamic.METHOD_FIELDS.getOpt(ck).optMap(t -> t);
        if (fieldTypeOpt.optIsNone()) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on dynamic string");
        }
        var strMethodVdOpt = DynUtil.runtimeValue(self);
        if (strMethodVdOpt.optIsNone()) {
            return EResult.err(loc, "TypeStringDynamic::field: method receiver has no dynamic source");
        }
        var strMethodVd = strMethodVdOpt.optUnwrap();
        return EResult.ok(new CodeValue(
                self.code(), EvalOutcome.ofValue(new ValueDynamic(strMethodVd.source(), fieldTypeOpt.optUnwrap()))));
    }
}
