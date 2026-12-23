package compilerxyz.main.eval.value.throw_;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.ScopeChains;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynException;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeGuarded;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionThrowConst(TypeThrowConst type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        if (xx.currentExceptionType.optIsNone()) {
            return EResult.err(loc, "throw not allowed: enclosing function did not declare an exception type");
        }
        var excType = xx.currentExceptionType.optUnwrap();
        var convertedOpt = erb.mustErCv(Eval.typecheckConvert(xx, loc, TypeForms.registerForm(xx, excType), argument));
        var payloadOpt = convertedOpt.optIsNone()
                ? Opt.<CodeDynamicReg>none()
                : erb.mustEr(DynUtil.materialize(xx, loc, convertedOpt.optUnwrap()));
        var destOpt = erb.mustErKeep(ScopeChains.excDest(xx, loc));
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var excInternal = JavaInternalName.fromClass(DynException.class);
        var errsType = TypeListDynamic.ofObject(GenExprErr.dynamicType());
        var ctorParam = errsType.typeIsEqual(xx, excType) ? TList.class : Object.class;
        var ctorDesc = JavaMethodDescriptor.fromParts(
                JavaDataDescriptor.DESC_VOID, TList.of(JavaDataDescriptor.fromClass(ctorParam)));
        var b = new JavaBytecodeBuilder(loc);
        var exc = b.newInstance(excInternal, ctorDesc, b.reg(payloadOpt.optUnwrap()));
        b.athrow(exc);
        var throwCode = b.code();
        var dest = destOpt.optUnwrap();
        Code outCode;
        if (dest.optIsSome()) {
            outCode = Code.target(
                    CodeDynamic.MEMBER, new CodeDynamic(loc, new JavaBytecodeGuarded(dest.optUnwrap(), throwCode)));
        } else {
            outCode = Code.target(CodeDynamic.MEMBER, throwCode);
        }
        return EResult.ok(new CodeValue(outCode, EvalOutcome.CONTROL_ENDED));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
