package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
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
        var erb = new Erb(loc);
        var baseDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeBoolDynamic(), base));
        var refDynOpt = erb.mustEr(DynUtil.materialize(xx, loc, new TypeBoolDynamic(), reference));
        if (baseDynOpt.optIsNone() || refDynOpt.optIsNone()) return erb.failed();
        var b = new JavaBytecodeBuilder(loc);
        var baseReg = b.reg(baseDynOpt.optUnwrap());
        var out = b.op(Opcodes.IXOR, JavaDataDescriptor.DESC_BOOL, baseReg, b.reg(refDynOpt.optUnwrap()));
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeBoolDynamic()));
    }
}
