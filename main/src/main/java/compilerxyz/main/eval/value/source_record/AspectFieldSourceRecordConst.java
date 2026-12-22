package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectField;
import compilerxyz.prelude.util.MustCast;

public record AspectFieldSourceRecordConst(TypeSourceRecordConst type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        if (self.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::field: no compile-time value");
        }
        var value = MustCast.mustCast(ValueSourceRecordConst.class, self.value().optUnwrap());
        var fieldOpt = value.fields().getOpt(key);
        if (fieldOpt.optIsNone()) {
            return EResult.err(loc, "Field '" + key.constKeyToCanonical() + "' not found on " + type.typeDesc());
        }
        return EResult.ok(new CodeValue(self.code(), EvalOutcome.ofValue(fieldOpt.optUnwrap())));
    }
}
