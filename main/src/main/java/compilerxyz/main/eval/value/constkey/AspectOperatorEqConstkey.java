package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.bool.TypeBoolConst;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectOperatorEq;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;

public final class AspectOperatorEqConstkey implements AspectOperatorEq {
    public static final AspectOperatorEqConstkey INSTANCE = new AspectOperatorEqConstkey();

    private AspectOperatorEqConstkey() {}

    private static Opt<ConstKey> constOf(ExprContext xx, CodeValue cv) {
        if (cv.value().optIsNone() || DynUtil.runtimeValue(cv).optIsSome()) return Opt.none();
        return switch (Eval.extractConstKey(xx, cv.value().optUnwrap())) {
            case Result.Ok<ConstKey, String> result -> Opt.some(result.value());
            case Result.Err<ConstKey, String> result -> Opt.none();
        };
    }

    @Override
    public EResult<CodeValue> aspectOperatorEqEq(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        var bk = constOf(xx, base);
        var rk = constOf(xx, reference);
        if (bk.optIsSome() && rk.optIsSome()) {
            Code concat;
            switch (Eval.codeConcat(xx, loc, base.code(), reference.code())) {
                case EResult.Ok<Code> result -> concat = result.value();
                case EResult.Failed<Code> result -> {
                    return result.failedReerr();
                }
            }
            return EResult.ok(new CodeValue(
                    concat,
                    EvalOutcome.ofValue(new ValueObjectConst(
                            new TypeBoolConst(), bk.optUnwrap().equals(rk.optUnwrap())))));
        }
        if (base.value().optIsNone() || reference.value().optIsNone()) {
            return EResult.err(loc, "constkey ==: operand has no value");
        }
        var erb = new Erb(loc);
        var baseDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeConstkeyDynamic(), base));
        var refDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeConstkeyDynamic(), reference));
        if (baseDynOpt.optIsNone() || refDynOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseDynOpt.optUnwrap());
        var refReg = b.reg(refDynOpt.optUnwrap());
        var out = b.invokeVirtual(
                JavaInternalName.fromClass(Object.class),
                "equals",
                JavaMethodDescriptor.fromParts(
                        JavaDataDescriptor.DESC_BOOL, TList.of(JavaDataDescriptor.fromClass(Object.class))),
                baseReg,
                refReg);
        return EResult.ok(DynUtil.regToValue(b.code(), out, new TypeBoolDynamic()));
    }
}
