package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.gen.AspectUnion;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import org.objectweb.asm.Opcodes;

public record AspectUnionOptionDynamic<T extends Type>(TypeOptionDynamic<T> type) implements AspectUnion {

    @Override
    public TList<AspectUnion.Variant> aspectUnionVariants() {
        var out = new TList<AspectUnion.Variant>();
        out.add(new AspectUnion.Variant(new ConstKey.Str("some"), type.elementType));
        out.add(new AspectUnion.Variant(new ConstKey.Str("none"), Record.empty()));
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
        var isSome = b.instanceOf(JavaInternalName.fromClass(Opt.Some.class), baseReg);
        if (variantIndex == 1) {
            isSome = b.op(Opcodes.IXOR, JavaDataDescriptor.DESC_BOOL, isSome, b.constBool(true));
        }
        return EResult.ok(DynUtil.regToValue(xx, b.code(), isSome, new TypeBoolDynamic()));
    }

    @Override
    public EResult<CodeValue> aspectUnionExtract(ExprContext xx, QExprId loc, CodeValue base, int variantIndex) {
        var erb = new Erb(loc);
        var baseOpt = erb.mustEr(DynUtil.materialize(xx, loc, type, base));
        if (baseOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseOpt.optUnwrap());
        if (variantIndex == 1) {
            return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.ofValue(Record.empty())));
        }
        var some =
                b.checkcast(JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Opt.Some.class)), baseReg);
        var value = b.invokeVirtual(GenCodegenDescriptors.SOME_VALUE, some);
        var elemConsumeOpt = erb.mustEr(GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, type.elementType)));
        if (elemConsumeOpt.optIsNone()) return erb.failed();
        var elemDesc = elemConsumeOpt.optUnwrap().aspectDynamicJvmClass(xx);
        if (elemDesc.value().startsWith("L") && !elemDesc.value().equals("Ljava/lang/Object;")) {
            value = b.checkcast(elemDesc, value);
        }
        return EResult.ok(DynUtil.regToValue(xx, b.code(), value, TypeForms.registerForm(xx, type.elementType)));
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
