package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.gen.AspectUnion;
import compilerxyz.main.gen.AspectUnion.Variant;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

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
        var baseRes = DynUtil.materialize(xx, loc, type, base);
        if (baseRes.hasErrors()) return baseRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseRes.requireValue("AspectUnionEResultDynamic::test base"));
        var hasErrors = b.invokeVirtual(GenCodegenDescriptors.E_RESULT_HAS_ERRORS, baseReg);
        var bool = JavaDataDescriptor.DESC_BOOL;
        if (variantIndex == OK) {
            return EResult.ok(DynUtil.regToValue(
                    b.code(), b.op(Opcodes.IXOR, bool, hasErrors, b.constBool(true)), new TypeBoolDynamic()));
        }
        var hasValue = b.invokeVirtual(GenCodegenDescriptors.E_RESULT_HAS_VALUE, baseReg);
        if (variantIndex == ERRS) {
            hasValue = b.op(Opcodes.IXOR, bool, hasValue, b.constBool(true));
        }
        return EResult.ok(
                DynUtil.regToValue(b.code(), b.op(Opcodes.IAND, bool, hasErrors, hasValue), new TypeBoolDynamic()));
    }

    @Override
    public EResult<CodeValue> aspectUnionExtract(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        var baseRes = DynUtil.materialize(xx, loc, type, base);
        if (baseRes.hasErrors()) return baseRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseRes.requireValue("AspectUnionEResultDynamic::extract base"));
        if (variantIndex == OK) return EResultVariants.value(xx, loc, b, baseReg, type.elementType(), "eresult ok");
        if (variantIndex == ERRS) return EResult.ok(EResultVariants.errs(b, baseReg));
        return EResult.ok(DynUtil.regToValue(b.code(), baseReg, new TypeEResultMixedDynamic(type.elementType())));
    }
}
