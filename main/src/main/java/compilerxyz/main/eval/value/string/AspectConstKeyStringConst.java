package compilerxyz.main.eval.value.string;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConstKey;
import compilerxyz.main.gen.Value;

public final class AspectConstKeyStringConst implements AspectConstKey {
    public static final AspectConstKeyStringConst INSTANCE = new AspectConstKeyStringConst();

    private AspectConstKeyStringConst() {}

    @Override
    public EResult<ConstKey> aspectConstKeyGet(ExprContext xx, QExprId loc, Value value) {
        return EResult.ok(new ConstKey.Str(AspectStringConstStringConst.INSTANCE.aspectStringConstGet(value)));
    }
}
