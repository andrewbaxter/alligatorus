package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectRecord;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectRecordRecord(Record type) implements AspectRecord {

    @Override
    public TOrderedMap<ConstKey, Type> aspectRecordFieldTypes() {
        var out = new TOrderedMap<ConstKey, Type>();
        for (var entry : type.fields()) out.put(entry.getKey(), Record.recordFieldType(entry.getValue()));
        return out;
    }

    @Override
    public TOrderedMap<ConstKey, EResult<CodeValue>> aspectRecordTakeFields(ExprContext xx, QExprId loc, Value value) {
        var r = MustCast.mustCast(Record.class, value);
        var out = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : r.fields()) {
            RecordField.EvalRes er;
            switch (entry.getValue()) {
                case RecordField.EvalRes recordField -> er = recordField;
                case RecordField.Dynamic recordField ->
                    throw new IllegalStateException("Record::recordTakeFields: field '"
                            + entry.getKey().constKeyToCanonical() + "' is not EvalRes-form");
            }
            out.put(entry.getKey(), er.result());
        }
        return out;
    }
}
