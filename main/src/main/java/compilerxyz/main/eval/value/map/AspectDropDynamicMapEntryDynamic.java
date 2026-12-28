package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record AspectDropDynamicMapEntryDynamic(TypeMapEntryDynamic type) implements AspectDropDynamic {

    @Override
    public EResult<CodeValue> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            throw new IllegalStateException("TypeMapEntryDynamic::drop: called on absent CodeValue");
        }
        var vd = MustCast.mustCast(ValueDynamic.class, cv.value().optUnwrap().valueUnderlying());
        var b = new JavaBytecodeBuilder(loc);
        boolean any = false;
        boolean ended = false;
        var dropErrors = new TList<ExprErr>();
        for (var spec : TList.of(type.keySpec(), type.valueSpec())) {
            var dropOpt = GenAspectDropDynamic.getMaybe(xx, spec.type());
            if (dropOpt.optIsNone()) continue;
            var access = new JavaBytecodeBuilder(loc);
            var child = TypeMapEntryDynamic.fieldReg(xx, access, DynUtil.sourceReg(xx, access, vd), spec);
            var childCv = DynUtil.regToValue(xx, access.code(), child, spec.type());
            CodeValue childDrop;
            switch (dropOpt.optUnwrap().aspectDropDynamicDrop(xx, loc, childCv)) {
                case EResult.Ok<CodeValue> result -> childDrop = result.value();
                case EResult.Failed<CodeValue> result -> {
                    dropErrors.addAll(result.failedErrors());
                    continue;
                }
            }
            b.add(access.code());
            var dropRes = b.addCode(loc, childDrop.code());
            if (dropRes.optIsSome()) dropErrors.addAll(dropRes.optUnwrap());
            any = true;
            if (childDrop.controlEnded()) {
                ended = true;
                break;
            }
        }
        if (!dropErrors.isEmpty()) return EResult.errs(dropErrors);
        EvalOutcome outcome = ended ? EvalOutcome.CONTROL_ENDED : EvalOutcome.NO_VALUE;
        if (!any) return EResult.ok(new CodeValue(Code.none(loc), outcome));
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), outcome));
    }
}
