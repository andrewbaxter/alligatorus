package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectLiftConstkeyDynamic implements AspectLift {
    public static final AspectLiftConstkeyDynamic INSTANCE = new AspectLiftConstkeyDynamic();

    private AspectLiftConstkeyDynamic() {}

    @Override
    public EResult<Value> aspectLiftLift(ExprContext xx, QExprId loc, Object externalHostValue) {
        return EResult.ok(
                new ValueObjectConst(new TypeConstkeyConst(), MustCast.mustCast(ConstKey.class, externalHostValue)));
    }
}
