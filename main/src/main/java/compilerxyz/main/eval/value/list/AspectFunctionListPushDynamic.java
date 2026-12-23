package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionListPushDynamic(TypeListPushDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var elementType = type.listType().elementType;
        var erb = new Erb(loc);
        var convertedOpt =
                erb.mustEr(Eval.typecheckConvert(xx, loc, TypeForms.registerForm(xx, elementType), argument));
        if (convertedOpt.optIsNone()) return erb.failed();
        var converted = convertedOpt.optUnwrap();
        var argOpt = erb.mustEr(DynUtil.materialize(xx, loc, converted));
        if (argOpt.optIsNone()) return erb.failed();
        var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (selfOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var selfReg = b.reg(selfOpt.optUnwrap());
        var argReg = b.reg(argOpt.optUnwrap());
        b.invokeVirtualVoid(type.listType().storeName, "add", type.listType().addDescriptor(xx), selfReg, argReg);
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
