package compilerxyz.main.eval.value.string;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectField;
import compilerxyz.prelude.util.MustCast;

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
        var strMethodVd =
                MustCast.mustCast(ValueDynamic.class, self.value().optUnwrap().valueUnderlying());
        return EResult.ok(new CodeValue(
                self.code(), EvalOutcome.ofValue(new ValueDynamic(strMethodVd.source(), fieldTypeOpt.optUnwrap()))));
    }
}
