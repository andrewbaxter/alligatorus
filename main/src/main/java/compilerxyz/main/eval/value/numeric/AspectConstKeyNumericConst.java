package compilerxyz.main.eval.value.numeric;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConstKey;
import compilerxyz.main.gen.AspectNumericConst;
import compilerxyz.main.gen.Value;

public record AspectConstKeyNumericConst(AspectNumericConst numeric) implements AspectConstKey {

    @Override
    public EResult<ConstKey> aspectConstKeyGet(ExprContext xx, QExprId loc, Value value) {
        var n = numeric.aspectNumericConstGet(value);
        var integer = Numerics.constInteger(numeric.aspectNumericConstKind(), n);
        if (integer.optIsNone()) {
            return EResult.err(loc, "the number " + n + " is not a key; numeric keys are integers");
        }
        return EResult.ok(new ConstKey.Int(integer.optUnwrap()));
    }
}
