package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectOperatorNe;
import org.objectweb.asm.Opcodes;

public final class AspectOperatorNeBoolDynamic implements AspectOperatorNe {
    public static final AspectOperatorNeBoolDynamic INSTANCE = new AspectOperatorNeBoolDynamic();

    private AspectOperatorNeBoolDynamic() {}

    @Override
    public EResult<CodeValue> aspectOperatorNeNe(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        var baseRes = DynUtil.materialize(xx, loc, new TypeBoolDynamic(), base);
        if (baseRes.hasErrors()) return baseRes.reerr();
        var refRes = DynUtil.materialize(xx, loc, new TypeBoolDynamic(), reference);
        if (refRes.hasErrors()) return refRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseRes.requireValue("bool ne base"));
        var out = b.op(
                Opcodes.IXOR, JavaDataDescriptor.DESC_BOOL, baseReg, b.reg(refRes.requireValue("bool ne reference")));
        return EResult.ok(DynUtil.regToValue(b.code(), out, new TypeBoolDynamic()));
    }
}
