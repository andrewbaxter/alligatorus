package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectOperatorAnd;
import org.objectweb.asm.Opcodes;

public final class AspectOperatorAndBoolDynamic implements AspectOperatorAnd {
    public static final AspectOperatorAndBoolDynamic INSTANCE = new AspectOperatorAndBoolDynamic();

    private AspectOperatorAndBoolDynamic() {}

    @Override
    public EResult<CodeValue> aspectOperatorAndAnd(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        return BoolShortCircuit.shortCircuit(xx, loc, base, reference, Opcodes.IFEQ, false);
    }
}
