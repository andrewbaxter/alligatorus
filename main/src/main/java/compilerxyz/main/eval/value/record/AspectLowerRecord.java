package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectLower;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TOrderedMap;

public final class AspectLowerRecord implements AspectLower {
    public static final AspectLowerRecord INSTANCE = new AspectLowerRecord();

    private AspectLowerRecord() {}

    @Override
    public EResult<CodeValue> aspectLowerLower(ExprContext xx, QExprId loc, Value value) {
        var record = MustCast.mustCast(Record.class, value);
        var fields = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        var erb = new Erb(loc);
        for (var entry : record.fields()) {
            switch (entry.getValue()) {
                case RecordField.Dynamic recordField -> {
                    if (!erb.errors().isEmpty()) return erb.failed();
                    return xx.target.targetLower(xx, loc, value);
                }
                case RecordField.EvalRes recordField -> {
                    var cvOpt = erb.mustEr(recordField.result());
                    if (cvOpt.optIsNone()) continue;
                    if (cvOpt.optUnwrap().value().optIsNone()) {
                        fields.put(entry.getKey(), recordField.result());
                        continue;
                    }
                    var innerOpt = erb.mustEr(ConstEval.lowerValue(
                            xx, loc, cvOpt.optUnwrap().value().optUnwrap()));
                    if (innerOpt.optIsNone()) continue;
                    fields.put(entry.getKey(), EResult.ok(innerOpt.optUnwrap()));
                }
            }
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return EResult.ok(xx.target.targetRecord(xx, loc, Code.none(loc), fields));
    }
}
