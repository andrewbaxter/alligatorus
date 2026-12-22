package compilerxyz.main.eval.value.option;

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
import compilerxyz.main.gen.GenOptions;
import compilerxyz.prelude.util.Opt;

public final class AspectFunctionOptionConstructorConst implements AspectFunction {
    public static final AspectFunctionOptionConstructorConst INSTANCE = new AspectFunctionOptionConstructorConst();

    private AspectFunctionOptionConstructorConst() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "TypeOptionConstructorConst::call: argument must have a compile-time value");
        }
        var argValue = argument.value().optUnwrap();
        var aspectTypeOpt = GenAspectType.getMaybe(xx, argValue.valueType());
        if (aspectTypeOpt.optIsNone()) {
            return DynUtil.typeConstructRuntime(xx, loc, self, argument, GenCodegenDescriptors.DYN_RUNTIME_OPTION_TYPE);
        }
        var elementType = aspectTypeOpt.optUnwrap().aspectTypeType(argValue);
        var optType = GenOptions.optionDynamic(xx, TypeForms.dynamicForm(xx, elementType));
        return switch (Eval.codeConcat(xx, loc, self.code(), argument.code())) {
            case EResult.Ok<Code> result ->
                EResult.ok(new CodeValue(
                        result.value(),
                        EvalOutcome.ofValue(new ValueObjectConst(new TypeTypeOption(optType), optType))));
            case EResult.Failed<Code> result -> result.failedReerr();
        };
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
