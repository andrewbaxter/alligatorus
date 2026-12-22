package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectSet;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.prelude.util.TList;

public record AspectSetRecord(Record type) implements AspectSet {

    @Override
    public EResult<CodeValue> aspectSetSet(ExprContext xx, QExprId loc, CodeValue base, CodeValue value) {
        return setFieldwise(xx, loc, base, value);
    }

    public static EResult<CodeValue> setFieldwise(ExprContext xx, QExprId loc, CodeValue base, CodeValue value) {
        var erb = new Erb(loc);
        var baseValue = base.value().optUnwrap();
        var newValue = value.value().optUnwrap();
        var baseRecordOpt = erb.mustEr(GenAspectRecord.get(xx, loc, baseValue.valueType()));
        var newRecordOpt = erb.mustEr(GenAspectRecord.get(xx, loc, newValue.valueType()));
        if (baseRecordOpt.optIsNone() || newRecordOpt.optIsNone()) return erb.failed();
        var baseFields = baseRecordOpt.optUnwrap().aspectRecordTakeFields(xx, loc, baseValue);
        var newFields = newRecordOpt.optUnwrap().aspectRecordTakeFields(xx, loc, newValue);
        for (var key : newFields.keySet()) {
            if (!baseFields.containsKey(key)) {
                erb.errPush("set: the value has a field '" + key.constKeyToCanonical() + "' the record place has not ("
                        + baseValue.valueType().typeDesc() + ")");
            }
        }
        var codes = new TList<Code>();
        codes.add(base.code());
        codes.add(value.code());
        for (var entry : baseFields.entrySet()) {
            var key = entry.getKey();
            var newFieldRes = newFields.getOpt(key);
            if (newFieldRes.optIsNone()) {
                erb.errPush("set: the value has no field '" + key.constKeyToCanonical() + "' of the record place ("
                        + baseValue.valueType().typeDesc() + ")");
                continue;
            }
            var baseFieldOpt = erb.mustEr(entry.getValue());
            var newFieldOpt = erb.mustEr(newFieldRes.optUnwrap());
            if (baseFieldOpt.optIsNone() || newFieldOpt.optIsNone()) continue;
            var baseField = baseFieldOpt.optUnwrap();
            var newField = newFieldOpt.optUnwrap();
            if (baseField.value().optIsNone() || newField.value().optIsNone()) {
                erb.errPush("set: field '" + key.constKeyToCanonical() + "' yields no value");
                continue;
            }
            var setOpt = erb.mustEr(
                    GenAspectSet.get(xx, loc, baseField.value().optUnwrap().valueType()));
            if (setOpt.optIsNone()) continue;
            var outOpt = erb.mustEr(setOpt.optUnwrap().aspectSetSet(xx, loc, baseField, newField));
            if (outOpt.optIsNone()) continue;
            var out = outOpt.optUnwrap();
            if (out.value().optIsSome()) {
                throw new IllegalStateException("AspectSetRecord: the set aspect of field '"
                        + key.constKeyToCanonical() + "' ("
                        + baseField.value().optUnwrap().valueType().typeDesc()
                        + ") yielded a value");
            }
            codes.add(out.code());
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        var seqOpt = erb.mustEr(xx.target.targetSeq(loc, codes));
        if (seqOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(seqOpt.optUnwrap(), EvalOutcome.NO_VALUE));
    }
}
