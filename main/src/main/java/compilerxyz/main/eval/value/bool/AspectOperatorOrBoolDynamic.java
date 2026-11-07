package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectOperatorOr;
import org.objectweb.asm.Opcodes;

public final class AspectOperatorOrBoolDynamic implements AspectOperatorOr {
    public static final AspectOperatorOrBoolDynamic INSTANCE = new AspectOperatorOrBoolDynamic();

    private AspectOperatorOrBoolDynamic() {}

    @Override
    public EResult<CodeValue> aspectOperatorOrOr(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        return BoolShortCircuit.shortCircuit(xx, loc, base, reference, Opcodes.IFNE, true);
    }
}
