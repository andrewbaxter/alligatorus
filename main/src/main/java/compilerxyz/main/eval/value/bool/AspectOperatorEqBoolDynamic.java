package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.gen.AspectOperatorEq;
import org.objectweb.asm.Opcodes;

public final class AspectOperatorEqBoolDynamic implements AspectOperatorEq {
    public static final AspectOperatorEqBoolDynamic INSTANCE = new AspectOperatorEqBoolDynamic();

    private AspectOperatorEqBoolDynamic() {}

    @Override
    public EResult<CodeValue> aspectOperatorEqEq(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        if (base.value().optIsNone() || reference.value().optIsNone()) {
            return EResult.err(loc, "bool eq: operand has no value");
        }
        var erb = new Erb(loc);
        var baseDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeBoolDynamic(), base));
        var refDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeBoolDynamic(), reference));
        if (baseDynOpt.optIsNone() || refDynOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseDynOpt.optUnwrap());
        var refReg = b.reg(refDynOpt.optUnwrap());
        var differ = new JumpKey();
        var end = new JumpKey();
        b.branch(Opcodes.IF_ICMPNE, differ, baseReg, refReg);
        b.jump(end, b.constBool(true));
        b.land(differ);
        b.jump(end, b.constBool(false));
        var resultType = new TypeBoolDynamic();
        var out = new JavaBytecodeReg(JvmSort.descriptor(xx, resultType));
        b.land(end, out);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, resultType));
    }
}
