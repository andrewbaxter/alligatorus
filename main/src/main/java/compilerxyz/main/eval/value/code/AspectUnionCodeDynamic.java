package compilerxyz.main.eval.value.code;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.gen.AspectUnion;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public final class AspectUnionCodeDynamic implements AspectUnion {
    public static final AspectUnionCodeDynamic INSTANCE = new AspectUnionCodeDynamic();

    private static final JavaInternalName CODE_INTNAME = JavaInternalName.fromClass(Code.class);

    private AspectUnionCodeDynamic() {}

    @Override
    public TList<AspectUnion.Variant> aspectUnionVariants() {
        var out = new TList<AspectUnion.Variant>();
        out.add(new AspectUnion.Variant(new ConstKey.Str("none"), Record.empty()));
        out.add(new AspectUnion.Variant(new ConstKey.Str("target"), new TypeCodeTargetDynamic()));
        return out;
    }

    @Override
    public EResult<CodeValue> aspectUnionTest(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        CodeDynamicReg baseDyn;
        switch (DynUtil.materialize(xx, loc, base)) {
            case EResult.Ok<CodeDynamicReg> result -> baseDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var desc = JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_BOOL, TList.of());
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseDyn);
        var isNone = b.invokeInterface(CODE_INTNAME, "codeIsNone", desc, baseReg);
        if (variantIndex == 1) {
            isNone = b.op(Opcodes.IXOR, JavaDataDescriptor.DESC_BOOL, isNone, b.constBool(true));
        }
        return EResult.ok(DynUtil.regToValue(xx, b.code(), isNone, new TypeBoolDynamic()));
    }

    @Override
    public EResult<CodeValue> aspectUnionExtract(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        CodeDynamicReg baseDyn;
        switch (DynUtil.materialize(xx, loc, base)) {
            case EResult.Ok<CodeDynamicReg> result -> baseDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseDyn);
        if (variantIndex == 0) {
            return EResult.ok(
                    new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.ofValue(Record.empty())));
        }
        var target = b.invokeStatic(GenCodegenDescriptors.CODE_TARGET_IMPL, baseReg);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), target, new TypeCodeTargetDynamic()));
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
