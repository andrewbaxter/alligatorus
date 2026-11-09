package compilerxyz.main.eval.value.ubyte;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectField;

public final class AspectFieldUbyteDynamic implements AspectField {
    public static final AspectFieldUbyteDynamic INSTANCE = new AspectFieldUbyteDynamic();

    private AspectFieldUbyteDynamic() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        var fieldTypeOpt = TypeUbyteDynamic.METHOD_FIELDS.getOpt(ck).optMap(t -> t);
        if (fieldTypeOpt.optIsNone()) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on dynamic ubyte");
        }
        return EResult.ok(DynUtil.methodRefOn(self, fieldTypeOpt.optUnwrap()));
    }
}
