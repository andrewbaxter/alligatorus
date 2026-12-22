package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenCodegenDescriptors;

public record AspectFieldEResultMixedDynamic(TypeEResultMixedDynamic type) implements AspectField {
    private static final ConstKey VALUE = new ConstKey.Str("value");
    private static final ConstKey ERRS = new ConstKey.Str("errs");

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        if (!key.equals(VALUE) && !key.equals(ERRS)) {
            return EResult.err(loc, "Field " + key.constKeyToCanonical() + " not found on a mixed eresult");
        }
        CodeDynamicReg selfDyn;
        switch (DynUtil.valueReg(xx, loc, self)) {
            case EResult.Ok<CodeDynamicReg> result -> selfDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        JavaBytecodeReg selfReg = b.reg(selfDyn);
        var mixed = b.checkcast(EResultVariants.desc(EResult.Mixed.class), selfReg);
        if (key.equals(VALUE)) {
            return EResultVariants.element(
                    xx, loc, b, b.invokeVirtual(GenCodegenDescriptors.MIXED_VALUE, mixed), type.elementType());
        }
        return EResult.ok(EResultVariants.errorList(xx, b, b.invokeVirtual(GenCodegenDescriptors.MIXED_ERRORS, mixed)));
    }
}
