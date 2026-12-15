package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConstKey;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TOrderedMap;

public final class AspectConstKeyRecord implements AspectConstKey {
    public static final AspectConstKeyRecord INSTANCE = new AspectConstKeyRecord();

    private AspectConstKeyRecord() {}

    @Override
    public EResult<ConstKey> aspectConstKeyGet(ExprContext xx, QExprId loc, Value value) {
        var record = MustCast.mustCast(Record.class, value);
        var entries = new TOrderedMap<ConstKey, ConstKey>();
        var erb = new Erb(loc);
        for (var field : record.fields()) {
            switch (field.getValue()) {
                case RecordField.Dynamic recordField ->
                    throw new IllegalStateException(
                            "AspectConstKeyRecord: a record with a run-time field answered AspectConstKey");
                case RecordField.EvalRes recordField -> {
                    var cvOpt = erb.mustEr(recordField.result());
                    if (cvOpt.optIsNone()) continue;
                    var cv = cvOpt.optUnwrap();
                    if (!cv.code().codeIsNone()) {
                        erb.errPush("field " + field.getKey().constKeyToCanonical()
                                + " of a record key runs code; key fields are constants");
                        continue;
                    }
                    var keyOpt =
                            erb.mustEr(Eval.extractConstKey(xx, loc, cv.value().optUnwrap()));
                    if (keyOpt.optIsNone()) continue;
                    entries.put(field.getKey(), keyOpt.optUnwrap());
                }
            }
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return EResult.ok(ConstKey.record(entries));
    }
}
