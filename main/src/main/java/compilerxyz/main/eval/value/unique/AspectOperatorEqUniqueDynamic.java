package compilerxyz.main.eval.value.unique;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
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
import compilerxyz.prelude.util.TList;

public final class AspectOperatorEqUniqueDynamic implements AspectOperatorEq {
    public static final AspectOperatorEqUniqueDynamic INSTANCE = new AspectOperatorEqUniqueDynamic();

    private AspectOperatorEqUniqueDynamic() {}

    @Override
    public EResult<CodeValue> aspectOperatorEqEq(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        var bu = TypeUniqueDynamic.extractUnique(xx, base);
        var ru = TypeUniqueDynamic.extractUnique(xx, reference);
        if (bu.optIsSome() && ru.optIsSome()) {
            return EResult.ok(new CodeValue(
                    Code.none(loc),
                    EvalOutcome.ofValue(new ValueObjectConst(
                            new TypeBoolConst(), bu.optUnwrap().equals(ru.optUnwrap())))));
        }
        if (base.value().optIsNone() || reference.value().optIsNone()) {
            return EResult.err(loc, "TypeUniqueDynamic::eq: operand has no value");
        }
        var erb = new Erb(loc);
        var baseOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeUniqueDynamic(), base));
        var refOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeUniqueDynamic(), reference));
        if (baseOpt.optIsNone() || refOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseOpt.optUnwrap());
        var refReg = b.reg(refOpt.optUnwrap());
        var out = b.invokeVirtual(
                JavaInternalName.fromClass(Object.class),
                "equals",
                JavaMethodDescriptor.fromParts(
                        JavaDataDescriptor.DESC_BOOL, TList.of(JavaDataDescriptor.fromClass(Object.class))),
                baseReg,
                refReg);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeBoolDynamic()));
    }
}
