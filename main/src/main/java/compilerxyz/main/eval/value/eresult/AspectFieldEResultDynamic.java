package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;

public record AspectFieldEResultDynamic<T extends Type>(TypeEResultDynamic<T> type) implements AspectField {
    private static final ConstKey HAS_ERRORS = new ConstKey.Str("has_errors");
    private static final ConstKey VALUE = new ConstKey.Str("value");

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        if (key.equals(HAS_ERRORS)) {
            var selfRes = DynUtil.valueReg(xx, loc, self);
            if (selfRes.hasErrors()) return selfRes.reerr();
            var b = new JavaBytecodeBuilder(loc);
            var out =
                    b.invokeVirtual(GenCodegenDescriptors.E_RESULT_HAS_ERRORS, b.reg(selfRes.requireValue("selfDyn")));
            return EResult.ok(DynUtil.regToValue(b.code(), out, new TypeBoolDynamic()));
        }
        if (key.equals(VALUE)) {
            var selfRes = DynUtil.valueReg(xx, loc, self);
            if (selfRes.hasErrors()) return selfRes.reerr();
            var b = new JavaBytecodeBuilder(loc);
            var selfReg = b.reg(selfRes.requireValue("selfDyn"));
            var what = b.constString("eresult.value");
            var value = b.invokeVirtual(GenCodegenDescriptors.E_RESULT_REQUIRE_VALUE, selfReg, what);
            var elemConsumeRes = GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, type.elementType()));
            if (elemConsumeRes.hasErrors()) return elemConsumeRes.reerr();
            var elemDesc = elemConsumeRes
                    .requireValue("TypeEResultDynamic::field value AspectDynamic")
                    .aspectDynamicJvmClass(xx);
            if (elemDesc.value().startsWith("L") && !elemDesc.value().equals("Ljava/lang/Object;")) {
                value = b.checkcast(elemDesc, value);
            }
            return EResult.ok(DynUtil.regToValue(b.code(), value, TypeForms.registerForm(xx, type.elementType())));
        }
        return EResult.err(loc, "Field " + key.constKeyToCanonical() + " not found on eresult");
    }
}
