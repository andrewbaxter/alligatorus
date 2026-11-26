package compilerxyz.main.eval.value.ushort;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;

public final class AspectFieldUshortConst implements AspectField {
    public static final AspectFieldUshortConst INSTANCE = new AspectFieldUshortConst();

    private AspectFieldUshortConst() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var dyn = new TypeUshortDynamic();
        return switch (Numerics.castTo(xx, loc, self, NumericKind.USHORT, dyn)) {
            case EResult.Ok<CodeValue> result ->
                GenAspectField.getMaybe(xx, dyn).optUnwrap().aspectFieldField(xx, loc, result.value(), key);
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }
}
