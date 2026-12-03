package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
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
            var erb = new Erb(loc);
            var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
            if (selfOpt.optIsNone()) return erb.failed();
            var b = new JavaBytecodeBuilder(loc);
            var some = b.checkcast(
                    JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Opt.Some.class)),
                    b.reg(selfOpt.optUnwrap()));
            var value = b.invokeVirtual(GenCodegenDescriptors.SOME_VALUE, some);
            var elemConsumeOpt =
                    erb.mustEr(GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, type.elementType)));
            if (elemConsumeOpt.optIsNone()) return erb.failed();
            var elemDesc = elemConsumeOpt.optUnwrap().aspectDynamicJvmClass(xx);
            if (elemDesc.value().startsWith("L") && !elemDesc.value().equals("Ljava/lang/Object;")) {
                value = b.checkcast(elemDesc, value);
            }
            return EResult.ok(DynUtil.regToValue(xx, b.code(), value, TypeForms.registerForm(xx, type.elementType)));
        }
        if (key.equals(IS_SOME)) {
            return switch (DynUtil.valueReg(xx, loc, self)) {
                case EResult.Ok<CodeDynamicReg> result -> {
                    var b = new JavaBytecodeBuilder(loc);
                    var out = b.instanceOf(JavaInternalName.fromClass(Opt.Some.class), b.reg(result.value()));
                    yield EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeBoolDynamic()));
                }
                case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
            };
        }
        return EResult.err(loc, "Field " + key.constKeyToCanonical() + " not found on option");
    }
}
