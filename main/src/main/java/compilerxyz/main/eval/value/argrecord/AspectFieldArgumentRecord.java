package compilerxyz.main.eval.value.argrecord;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectField;
import compilerxyz.prelude.util.MustCast;

public final class AspectFieldArgumentRecord implements AspectField {
    public static final AspectFieldArgumentRecord INSTANCE = new AspectFieldArgumentRecord();

    private AspectFieldArgumentRecord() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        var record = MustCast.mustCast(ArgumentRecord.class, self.value().optUnwrap());
        var entryOpt = record.fields().getOpt(ck);
        if (entryOpt.optIsNone()) {
            return EResult.err(loc, "Field '" + ck.constKeyToCanonical() + "' not found on argument record");
        }
        var entry = entryOpt.optUnwrap();
        return EResult.ok(entry.binding()
                .bindingUse(
                        xx, loc, new BindingSetterArgumentField(record.fields(), ck, record.setter()), Code.none(loc)));
    }
}
