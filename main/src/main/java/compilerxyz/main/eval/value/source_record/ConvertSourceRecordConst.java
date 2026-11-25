package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TOrderedMap;

public record ConvertSourceRecordConst(TypeSourceRecordConst type) {

    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::convertToDynamic: no compile-time value");
        }
        var value = MustCast.mustCast(ValueSourceRecordConst.class, cv.value().optUnwrap());
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : value.fields()) {
            parts.put(entry.getKey(), EResult.ok(new CodeValue(Code.none(loc), EvalOutcome.ofValue(entry.getValue()))));
        }
        var recordCv = new CodeValue(cv.code(), EvalOutcome.ofValue(TypeCompositeDynamic.hostValue(parts)));
        return type.dynamic().typeCastFrom(xx, loc, recordCv);
    }
}
