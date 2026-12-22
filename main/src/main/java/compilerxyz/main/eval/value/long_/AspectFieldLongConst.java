package compilerxyz.main.eval.value.long_;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;

public final class AspectFieldLongConst implements AspectField {
    public static final AspectFieldLongConst INSTANCE = new AspectFieldLongConst();

    private AspectFieldLongConst() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var dyn = new TypeLongDynamic();
        return switch (Numerics.castTo(xx, loc, self, NumericKind.LONG, dyn)) {
            case EResult.Ok<CodeValue> result ->
                GenAspectField.getMaybe(xx, dyn).optUnwrap().aspectFieldField(xx, loc, result.value(), key);
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }
}
