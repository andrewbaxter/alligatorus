package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.Opt;

public final class AspectFunctionEResultConstructorConst implements AspectFunction {
    public static final AspectFunctionEResultConstructorConst INSTANCE = new AspectFunctionEResultConstructorConst();

    private AspectFunctionEResultConstructorConst() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "TypeEResultConstructorConst::call: argument must have a compile-time value");
        }
        var argValue = argument.value().optUnwrap();
        var aspectTypeOpt = GenAspectType.getMaybe(xx, argValue.valueType());
        if (aspectTypeOpt.optIsNone()) {
            return DynUtil.typeConstructRuntime(
                    xx, loc, self, argument, GenCodegenDescriptors.DYN_RUNTIME_ERESULT_TYPE);
        }
        var elementType = aspectTypeOpt.optUnwrap().aspectTypeType(argValue);
        switch (DynUtil.requireBoxedTypeArgument(xx, loc, "eresult element type", elementType)) {
            case EResult.Ok<Type> result -> {}
            case EResult.Failed<Type> result -> {
                return result.failedReerr();
            }
        }
        var eresultType = new TypeEResultDynamic<>(TypeForms.dynamicForm(xx, elementType));
        Code concat;
        switch (Eval.codeConcat(xx, loc, self.code(), argument.code())) {
            case EResult.Ok<Code> result -> concat = result.value();
            case EResult.Failed<Code> result -> {
                return result.failedReerr();
            }
        }
        return EResult.ok(new CodeValue(
                concat, EvalOutcome.ofValue(new ValueObjectConst(new TypeTypeEResult<>(eresultType), eresultType))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
