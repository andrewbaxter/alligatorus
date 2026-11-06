package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectRecord;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectRecordCompositeDynamic(TypeCompositeDynamic type) implements AspectRecord {
    @Override
    public TOrderedMap<ConstKey, Type> aspectRecordFieldTypes() {
        var out = new TOrderedMap<ConstKey, Type>();
        for (var entry : type.fields()) out.put(entry.getKey(), TypeCompositeDynamic.fieldType(entry.getValue()));
        return out;
    }

    @Override
    public TOrderedMap<ConstKey, EResult<CodeValue>> aspectRecordTakeFields(ExprContext xx, QExprId loc, Value value) {
        return type.takeParts(xx, loc, value);
    }
}
