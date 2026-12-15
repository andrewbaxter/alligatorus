package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConstKey;
import compilerxyz.main.gen.Value;

public final class AspectConstKeyBoolConst implements AspectConstKey {
    public static final AspectConstKeyBoolConst INSTANCE = new AspectConstKeyBoolConst();

    private AspectConstKeyBoolConst() {}

    @Override
    public EResult<ConstKey> aspectConstKeyGet(ExprContext xx, QExprId loc, Value value) {
        return EResult.ok(new ConstKey.Bool(AspectBoolConstBoolConst.INSTANCE.aspectBoolConstGet(value)));
    }
}
