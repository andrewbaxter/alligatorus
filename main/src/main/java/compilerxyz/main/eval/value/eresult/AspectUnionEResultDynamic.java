package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.gen.AspectUnion;
import compilerxyz.main.gen.AspectUnion.Variant;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.prelude.util.TList;

public record AspectUnionEResultDynamic<T extends Type>(TypeEResultDynamic<T> type) implements AspectUnion {
    private static final int OK = 0;
    private static final int ERRS = 1;

    @Override
    public TList<Variant> aspectUnionVariants() {
        var out = new TList<Variant>();
        out.add(new Variant(new ConstKey.Str("ok"), type.elementType()));
        out.add(new Variant(new ConstKey.Str("errs"), TypeListDynamic.ofObject(GenExprErr.dynamicType())));
        out.add(new Variant(new ConstKey.Str("mixed"), new TypeEResultMixedDynamic(type.elementType())));
        return out;
    }

    @Override
    public EResult<CodeValue> aspectUnionTest(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        CodeDynamicReg baseDyn;
        switch (DynUtil.materialize(xx, loc, type, base)) {
            case EResult.Ok<CodeDynamicReg> result -> baseDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseDyn);
        var variantClass =
                variantIndex == OK ? EResult.Ok.class : variantIndex == ERRS ? EResult.Errs.class : EResult.Mixed.class;
        var is = b.instanceOf(JavaInternalName.fromClass(variantClass), baseReg);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), is, new TypeBoolDynamic()));
    }

    @Override
    public EResult<CodeValue> aspectUnionExtract(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        CodeDynamicReg baseDyn;
        switch (DynUtil.materialize(xx, loc, type, base)) {
            case EResult.Ok<CodeDynamicReg> result -> baseDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseDyn);
        if (variantIndex == OK) {
            var ok = b.checkcast(EResultVariants.desc(EResult.Ok.class), baseReg);
            return EResultVariants.element(
                    xx, loc, b, b.invokeVirtual(GenCodegenDescriptors.OK_VALUE, ok), type.elementType());
        }
        if (variantIndex == ERRS) {
            var errs = b.checkcast(EResultVariants.desc(EResult.Errs.class), baseReg);
            return EResult.ok(
                    EResultVariants.errorList(xx, b, b.invokeVirtual(GenCodegenDescriptors.ERRS_ERRORS, errs)));
        }
        return EResult.ok(DynUtil.regToValue(xx, b.code(), baseReg, new TypeEResultMixedDynamic(type.elementType())));
    }

    @Override
    public boolean aspectUnionFallbackAllowed() {
        return false;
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
