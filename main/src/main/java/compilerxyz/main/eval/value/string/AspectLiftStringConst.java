package compilerxyz.main.eval.value.string;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectLiftStringConst implements AspectLift {
    public static final AspectLiftStringConst INSTANCE = new AspectLiftStringConst();

    private AspectLiftStringConst() {}

    @Override
    public EResult<Value> aspectLiftLift(ExprContext xx, QExprId loc, Object externalHostValue) {
        var str = MustCast.mustCast(String.class, externalHostValue);
        return EResult.ok(new ValueObjectConst(new TypeStringConst(), str));
    }
}
