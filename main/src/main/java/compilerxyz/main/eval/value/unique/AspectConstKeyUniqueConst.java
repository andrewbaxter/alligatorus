package compilerxyz.main.eval.value.unique;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectConstKey;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectConstKeyUniqueConst implements AspectConstKey {
    public static final AspectConstKeyUniqueConst INSTANCE = new AspectConstKeyUniqueConst();

    private AspectConstKeyUniqueConst() {}

    @Override
    public EResult<ConstKey> aspectConstKeyGet(ExprContext xx, QExprId loc, Value value) {
        return EResult.ok(new ConstKey.Uniq(MustCast.mustCast(
                Unique.class, MustCast.mustCast(ValueObjectConst.class, value).data())));
    }
}
