package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.eval.CallRecords;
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
import compilerxyz.main.eval.dynamic.DefSetFunctionsEmitter;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.function.TypeFunctionConst;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionSourceFunctionConst(TypeSourceFunctionConst type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue function, CodeValue argument) {
        CallRecords.called(xx, type.data());
        var set = type.data().set;
        if (set == null) {
            return EResult.err(loc, "TypeSourceFunctionConst::call: definition set function has no set reference");
        }
        if (type.data().argType.optIsNone()) {
            return EResult.err(loc, "TypeSourceFunctionConst::call: definition set function missing arg type");
        }
        var argType = type.data().argType.optUnwrap();
        var retType = type.data().retType;
        var klass = JavaInternalName.of(DefSetFunctionsEmitter.functionsInternalName(set.defSetId));
        var methodName = type.data().jvmMethodName;
        var erb = new Erb(loc);
        var convertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, argType, argument));
        if (convertedOpt.optIsNone()) return erb.failed();
        var positionalOpt = erb.mustEr(DynUtil.destructurePositional(xx, loc, argType, convertedOpt.optUnwrap()));
        var descOpt = erb.mustEr(TypeFunctionConst.descriptorFor(xx, argType, retType, false, false));
        if (positionalOpt.optIsNone() || descOpt.optIsNone()) return erb.failed();
        var positional = positionalOpt.optUnwrap();

        var b = new JavaBytecodeBuilder(loc);
        b.defSet(set);
        var carryAdd = b.addCode(loc, positional.carry());
        if (carryAdd.optIsSome()) return EResult.errs(carryAdd.optUnwrap());
        var invocation = DynUtil.invokeStaticFunction(
                xx, loc, b, klass, methodName, descOpt.optUnwrap(), false, false, positional.args());
        if (retType.optIsNone() || invocation.optIsNone()) {
            return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
        }
        return DynUtil.registerValue(xx, loc, b.code(), invocation.optUnwrap(), retType.optUnwrap());
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return type.data().exceptionType;
    }
}
