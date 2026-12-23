package compilerxyz.main.eval.value.function;

import compilerxyz.main.eval.CallRecords;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionSourceMethodDynamic(TypeSourceMethodDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        CallRecords.called(xx, type.method());
        var callRes = TypeMethodShared.callDynamic(
                xx,
                loc,
                self,
                argument,
                type.arg(),
                type.ret(),
                type.klass(),
                type.methodName(),
                type.descriptor(),
                type.isInterface(),
                type.needsEvalContext(),
                false,
                false);
        if (type.set().optIsNone()) return callRes;
        CodeValue call;
        switch (callRes) {
            case EResult.Ok<CodeValue> result -> call = result.value();
            case EResult.Failed<CodeValue> result -> {
                return callRes;
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        b.defSet(type.set().optUnwrap());
        var carryRes = b.addCode(loc, call.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), call.outcome()));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return type.exception();
    }
}
