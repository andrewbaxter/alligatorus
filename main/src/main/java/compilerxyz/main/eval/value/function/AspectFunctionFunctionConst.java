package compilerxyz.main.eval.value.function;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionFunctionConst(TypeFunctionConst type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var argType = type.arg();
        var argList = new TList<CodeDynamicReg>();
        DynUtil.Positional positional;
        if (DynUtil.zeroArgSignature(xx, argType)) {
            positional = new DynUtil.Positional(Code.none(loc), new TList<>());
        } else {
            CodeValue converted;
            switch (Eval.typecheckConvert(xx, loc, argType, argument)) {
                case EResult.Ok<CodeValue> result -> converted = result.value();
                case EResult.Failed<CodeValue> result -> {
                    return result.failedReerr();
                }
            }
            switch (DynUtil.destructurePositional(xx, loc, argType, converted)) {
                case EResult.Ok<DynUtil.Positional> result -> positional = result.value();
                case EResult.Failed<DynUtil.Positional> result -> {
                    return result.failedReerr();
                }
            }
        }
        for (var c : positional.args()) {
            argList.add(c);
        }
        JavaMethodDescriptor desc;
        switch (TypeFunctionConst.descriptorFor(
                xx, type.arg(), type.ret(), type.needsEvalContext(), type.needsCallSite())) {
            case EResult.Ok<JavaMethodDescriptor> result -> desc = result.value();
            case EResult.Failed<JavaMethodDescriptor> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryAdd = b.addCode(loc, positional.carry());
        if (carryAdd.optIsSome()) return EResult.errs(carryAdd.optUnwrap());
        var invocation = DynUtil.invokeStaticFunction(
                xx,
                loc,
                b,
                type.klass(),
                type.methodName(),
                desc,
                type.needsEvalContext(),
                type.needsCallSite(),
                argList);
        if (type.ret().optIsNone() || invocation.optIsNone()) {
            return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
        }
        return DynUtil.registerValue(
                xx, loc, b.code(), invocation.optUnwrap(), type.ret().optUnwrap());
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
