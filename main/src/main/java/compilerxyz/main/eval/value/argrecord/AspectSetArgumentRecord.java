package compilerxyz.main.eval.value.argrecord;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.record.AspectSetRecord;
import compilerxyz.main.gen.AspectSet;

public record AspectSetArgumentRecord(TypeArgumentRecord type) implements AspectSet {

    @Override
    public EResult<CodeValue> aspectSetSet(ExprContext xx, QExprId loc, CodeValue base, CodeValue value) {
        return AspectSetRecord.setFieldwise(xx, loc, base, value);
    }
}
