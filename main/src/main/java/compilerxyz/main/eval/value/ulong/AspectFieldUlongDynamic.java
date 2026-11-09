package compilerxyz.main.eval.value.ulong;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectField;

public final class AspectFieldUlongDynamic implements AspectField {
    public static final AspectFieldUlongDynamic INSTANCE = new AspectFieldUlongDynamic();

    private AspectFieldUlongDynamic() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        var fieldTypeOpt = TypeUlongDynamic.METHOD_FIELDS.getOpt(ck).optMap(t -> t);
        if (fieldTypeOpt.optIsNone()) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on dynamic ulong");
        }
        return EResult.ok(DynUtil.methodRefOn(self, fieldTypeOpt.optUnwrap()));
    }
}
