package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.Opt;

public record AspectFieldOptionDynamic<T extends Type>(TypeOptionDynamic<T> type) implements AspectField {
    private static final ConstKey VALUE = new ConstKey.Str("value");
    private static final ConstKey IS_SOME = new ConstKey.Str("is_some");

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        if (key.equals(VALUE)) {
            var selfRes = DynUtil.valueReg(xx, loc, self);
            if (selfRes.hasErrors()) return selfRes.reerr();
            var b = new JavaBytecodeBuilder(loc);
            var some = b.checkcast(
                    JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Opt.Some.class)),
                    b.reg(selfRes.requireValue("selfDyn")));
            var value = b.invokeVirtual(GenCodegenDescriptors.SOME_VALUE, some);
            var elemConsumeRes = GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, type.elementType));
            if (elemConsumeRes.hasErrors()) return elemConsumeRes.reerr();
            var elemDesc = elemConsumeRes
                    .requireValue("TypeOptionDynamic::field value AspectDynamic")
                    .aspectDynamicJvmClass(xx);
            if (elemDesc.value().startsWith("L") && !elemDesc.value().equals("Ljava/lang/Object;")) {
                value = b.checkcast(elemDesc, value);
            }
            return EResult.ok(DynUtil.regToValue(b.code(), value, TypeForms.registerForm(xx, type.elementType)));
        }
        if (key.equals(IS_SOME)) {
            var selfRes = DynUtil.valueReg(xx, loc, self);
            if (selfRes.hasErrors()) return selfRes.reerr();
            var b = new JavaBytecodeBuilder(loc);
            var out = b.instanceOf(JavaInternalName.fromClass(Opt.Some.class), b.reg(selfRes.requireValue("selfDyn")));
            return EResult.ok(DynUtil.regToValue(b.code(), out, new TypeBoolDynamic()));
        }
        return EResult.err(loc, "Field " + key.constKeyToCanonical() + " not found on option");
    }
}
