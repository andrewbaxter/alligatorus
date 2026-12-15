package compilerxyz.main.eval.value.code;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.bool.TypeBoolConst;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.gen.AspectUnion;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public final class AspectUnionCodeConst implements AspectUnion {
    public static final AspectUnionCodeConst INSTANCE = new AspectUnionCodeConst();

    private AspectUnionCodeConst() {}

    @Override
    public TList<AspectUnion.Variant> aspectUnionVariants() {
        return AspectUnionCodeDynamic.INSTANCE.aspectUnionVariants();
    }

    @Override
    public EResult<CodeValue> aspectUnionTest(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        if (base.value().optIsNone()) {
            return EResult.err(loc, "code::test: no compile-time value");
        }
        var codeObj = MustCast.mustCast(
                Code.class,
                MustCast.mustCast(ValueObjectConst.class, base.value().optUnwrap())
                        .data());
        var matches = variantIndex == 0 ? codeObj.codeIsNone() : !codeObj.codeIsNone();
        return EResult.ok(
                new CodeValue(base.code(), EvalOutcome.ofValue(new ValueObjectConst(new TypeBoolConst(), matches))));
    }

    @Override
    public EResult<CodeValue> aspectUnionExtract(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        if (variantIndex == 0) {
            return EResult.ok(new CodeValue(base.code(), EvalOutcome.ofValue(Record.empty())));
        }
        CodeValue dynamic;
        switch (Eval.typecheckConvert(xx, loc, new TypeCodeDynamic(), base)) {
            case EResult.Ok<CodeValue> result -> dynamic = result.value();
            case EResult.Failed<CodeValue> result -> {
                return result.failedReerr();
            }
        }
        return AspectUnionCodeDynamic.INSTANCE.aspectUnionExtract(xx, loc, dynamic, variantIndex);
    }

    @Override
    public boolean aspectUnionFallbackAllowed() {
        return true;
    }

    @Override
    public boolean aspectUnionActive(int variantIndex) {
        return true;
    }

    @Override
    public EResult<CodeValue> aspectUnionNarrow(
            ExprContext xx, QExprId loc, CodeValue base, TList<Integer> variantIndices) {
        return EResult.ok(base);
    }
}
