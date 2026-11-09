package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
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
            case Result.Ok<ConstKey, String> ok -> Opt.some(ok.value());
            case Result.Err<ConstKey, String> err -> Opt.none();
        };
    }

    @Override
    public EResult<CodeValue> aspectOperatorEqEq(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        var bk = constOf(xx, base);
        var rk = constOf(xx, reference);
        if (bk.optIsSome() && rk.optIsSome()) {
            var concatRes = Eval.codeConcat(xx, loc, base.code(), reference.code());
            if (concatRes.hasErrors()) return concatRes.reerr();
            return EResult.ok(new CodeValue(
                    concatRes.requireValue("constkey eq code"),
                    EvalOutcome.ofValue(new ValueObjectConst(
                            new TypeBoolConst(), bk.optUnwrap().equals(rk.optUnwrap())))));
        }
        if (base.value().optIsNone() || reference.value().optIsNone()) {
            return EResult.err(loc, "constkey ==: operand has no value");
        }
        var baseRes = DynUtil.materialize(xx, loc, new TypeConstkeyDynamic(), base);
        if (baseRes.hasErrors()) return baseRes.reerr();
        var refRes = DynUtil.materialize(xx, loc, new TypeConstkeyDynamic(), reference);
        if (refRes.hasErrors()) return refRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseRes.requireValue("constkey eq base"));
        var refReg = b.reg(refRes.requireValue("constkey eq reference"));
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
