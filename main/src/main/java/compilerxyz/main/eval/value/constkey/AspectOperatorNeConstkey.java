package compilerxyz.main.eval.value.constkey;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectOperatorNe;
import compilerxyz.main.gen.GenAspectOperatorBitNot;

public final class AspectOperatorNeConstkey implements AspectOperatorNe {
    public static final AspectOperatorNeConstkey INSTANCE = new AspectOperatorNeConstkey();

    private AspectOperatorNeConstkey() {}

    @Override
    public EResult<CodeValue> aspectOperatorNeNe(ExprContext xx, QExprId loc, CodeValue base, CodeValue reference) {
        var eqRes = AspectOperatorEqConstkey.INSTANCE.aspectOperatorEqEq(xx, loc, base, reference);
        if (eqRes.hasErrors()) return eqRes.reerr();
        var eq = eqRes.requireValue("constkey ne eq");
        var notRes = GenAspectOperatorBitNot.get(xx, loc, eq.value().optUnwrap().valueType());
        if (notRes.hasErrors()) return notRes.reerr();
        return notRes.requireValue("constkey ne bitnot").aspectOperatorBitNotBitNot(xx, loc, eq);
    }
}
