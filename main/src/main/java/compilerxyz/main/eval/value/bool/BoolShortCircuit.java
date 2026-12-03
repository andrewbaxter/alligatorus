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

final class BoolShortCircuit {
    private BoolShortCircuit() {}

    static EResult<CodeValue> shortCircuit(
            ExprContext xx, QExprId loc, CodeValue base, CodeValue reference, int decidedBranch, boolean decided) {
        var erb = new Erb(loc);
        var baseDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeBoolDynamic(), base));
        var refDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeBoolDynamic(), reference));
        if (baseDynOpt.optIsNone() || refDynOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var decidedKey = new JumpKey();
        var end = new JumpKey();
        b.branch(decidedBranch, decidedKey, b.reg(baseDynOpt.optUnwrap()));
        b.jump(end, b.reg(refDynOpt.optUnwrap()));
        b.land(decidedKey);
        b.jump(end, b.constBool(decided));
        var resultType = new TypeBoolDynamic();
        var out = new JavaBytecodeReg(JvmSort.descriptor(xx, resultType));
        b.land(end, out);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, resultType));
    }
}
