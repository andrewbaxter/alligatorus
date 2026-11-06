package compilerxyz.main.eval.value.compile_errors;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynCompileErrors;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class AspectFunctionCompileErrorsConst implements AspectFunction {
    public static final AspectFunctionCompileErrorsConst INSTANCE = new AspectFunctionCompileErrorsConst();

    private AspectFunctionCompileErrorsConst() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        Type errsType = TypeListDynamic.ofObject(GenExprErr.dynamicType());
        var erb = new Erb(loc);
        var convertedOpt = erb.mustErCv(Eval.typecheckConvert(xx, loc, errsType, argument));
        if (convertedOpt.optIsNone()) {
            return EResult.errs(erb.errors());
        }
        var converted = convertedOpt.optUnwrap();
        var errsRes = DynUtil.materialize(xx, loc, converted);
        if (errsRes.hasErrors()) return errsRes.reerr();
        var internal = JavaInternalName.fromClass(DynCompileErrors.class);
        var ctorDesc = JavaMethodDescriptor.fromParts(
                JavaDataDescriptor.DESC_VOID, TList.of(JavaDataDescriptor.fromClass(TList.class)));
        var b = new JavaBytecodeBuilder(loc);
        var thrown = b.newInstance(internal, ctorDesc, b.reg(errsRes.requireValue("compile errors")));
        b.athrow(thrown);
        return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.CONTROL_ENDED));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
