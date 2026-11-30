package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectConstKey;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectConstKeyConstkeyConst implements AspectConstKey {
    public static final AspectConstKeyConstkeyConst INSTANCE = new AspectConstKeyConstkeyConst();

    private AspectConstKeyConstkeyConst() {}

    @Override
    public EResult<ConstKey> aspectConstKeyGet(ExprContext xx, QExprId loc, Value value) {
        return EResult.ok(MustCast.mustCast(
                ConstKey.class, MustCast.mustCast(ValueObjectConst.class, value).data()));
    }
}
