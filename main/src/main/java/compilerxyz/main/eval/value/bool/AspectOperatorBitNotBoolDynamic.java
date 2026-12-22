package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.gen.AspectOperatorBitNot;
import org.objectweb.asm.Opcodes;

public final class AspectOperatorBitNotBoolDynamic implements AspectOperatorBitNot {
    public static final AspectOperatorBitNotBoolDynamic INSTANCE = new AspectOperatorBitNotBoolDynamic();

    private AspectOperatorBitNotBoolDynamic() {}

    @Override
    public EResult<CodeValue> aspectOperatorBitNotBitNot(ExprContext xx, QExprId loc, CodeValue base) {
        CodeDynamicReg baseDyn;
        switch (DynUtil.materialize(xx, loc, new TypeBoolDynamic(), base)) {
            case EResult.Ok<CodeDynamicReg> result -> baseDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var out = b.op(Opcodes.IXOR, JavaDataDescriptor.DESC_BOOL, b.reg(baseDyn), b.constBool(true));
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeBoolDynamic()));
    }
}
