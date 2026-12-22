package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectFunction;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionInterfaceMethodBuiltin(TypeInterfaceMethodBuiltin type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var splitOpt = erb.mustEr(DynUtil.methodRefSplitArgument(
                xx, loc, type.method().arg(), argument, "interface method '" + type.name() + "'"));
        if (splitOpt.optIsNone()) return erb.failed();
        var split = splitOpt.optUnwrap();
        var receiverOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, type.receiverType(), split.receiver()));
        if (receiverOpt.optIsNone()) return erb.failed();
        var receiverDynOpt = erb.mustEr(GenAspectConsumeDynamic.getMaybe(xx, type.receiverType())
                .optUnwrap()
                .aspectConsumeDynamicToDynamic(xx, loc, receiverOpt.optUnwrap()));
        if (receiverDynOpt.optIsNone()) return erb.failed();
        return GenAspectFunction.getMaybe(xx, type.method())
                .optUnwrap()
                .aspectFunctionCall(xx, loc, receiverDynOpt.optUnwrap(), split.methodArgs());
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return GenAspectFunction.getMaybe(xx, type.method()).optUnwrap().aspectFunctionExceptionType(xx, loc, self);
    }
}
