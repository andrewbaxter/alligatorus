package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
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
        var baseRes = DynUtil.materialize(xx, loc, new TypeBoolDynamic(), base);
        if (baseRes.hasErrors()) return baseRes.reerr();
        var refRes = DynUtil.materialize(xx, loc, new TypeBoolDynamic(), reference);
        if (refRes.hasErrors()) return refRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var decidedKey = new JumpKey();
        var end = new JumpKey();
        b.branch(decidedBranch, decidedKey, b.reg(baseRes.requireValue("bool short-circuit base")));
        b.jump(end, b.reg(refRes.requireValue("bool short-circuit reference")));
        b.land(decidedKey);
        b.jump(end, b.constBool(decided));
        var resultType = new TypeBoolDynamic();
        var out = new JavaBytecodeReg(JvmSort.descriptor(xx, resultType));
        b.land(end, out);
        return EResult.ok(DynUtil.regToValue(b.code(), out, resultType));
    }
}
