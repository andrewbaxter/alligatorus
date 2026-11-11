package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionMapGetFnDynamic(TypeMapGetFnDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var keyConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, type.keyType(), argument));
        if (keyConvertedOpt.optIsNone()) return erb.failed();
        var keyConverted = keyConvertedOpt.optUnwrap();
        var keyOpt = erb.mustEr(DynUtil.materialize(xx, loc, keyConverted));
        if (keyOpt.optIsNone()) return erb.failed();
        var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (selfOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var selfReg = b.reg(selfOpt.optUnwrap());
        var k = b.reg(keyOpt.optUnwrap());
        var out = b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_MAP_GET, selfReg, k);
        var valueConsumeOpt = erb.mustEr(GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, type.valueType())));
        if (valueConsumeOpt.optIsNone()) return erb.failed();
        var valueDesc = valueConsumeOpt.optUnwrap().aspectDynamicJvmClass(xx);
        if (valueDesc.value().startsWith("L") && !valueDesc.value().equals("Ljava/lang/Object;")) {
            out = b.checkcast(valueDesc, out);
        }
        return DynUtil.elementUse(xx, loc, TypeForms.registerForm(xx, type.valueType()), out, b);
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
