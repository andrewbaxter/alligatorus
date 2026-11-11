package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.gen.AspectField;

public record AspectFieldEResultMixedDynamic(TypeEResultMixedDynamic type) implements AspectField {
    private static final ConstKey VALUE = new ConstKey.Str("value");
    private static final ConstKey ERRS = new ConstKey.Str("errs");

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        if (!key.equals(VALUE) && !key.equals(ERRS)) {
            return EResult.err(loc, "Field " + key.constKeyToCanonical() + " not found on a mixed eresult");
        }
        var selfRes = DynUtil.valueReg(xx, loc, self);
        if (selfRes.hasErrors()) return selfRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        JavaBytecodeReg selfReg = b.reg(selfRes.requireValue("AspectFieldEResultMixedDynamic self"));
        if (key.equals(VALUE))
            return EResultVariants.value(xx, loc, b, selfReg, type.elementType(), "eresult mixed value");
        return EResult.ok(EResultVariants.errs(b, selfReg));
    }
}
