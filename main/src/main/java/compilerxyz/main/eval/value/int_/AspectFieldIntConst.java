package compilerxyz.main.eval.value.int_;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;

public final class AspectFieldIntConst implements AspectField {
    public static final AspectFieldIntConst INSTANCE = new AspectFieldIntConst();

    private AspectFieldIntConst() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var dyn = new TypeIntDynamic();
        CodeValue converted;
        switch (Numerics.castTo(xx, loc, self, NumericKind.INT, dyn)) {
            case EResult.Ok<CodeValue> result -> converted = result.value();
            case EResult.Failed<CodeValue> result -> {
                return result.failedReerr();
            }
        }
        return GenAspectField.getMaybe(xx, dyn).optUnwrap().aspectFieldField(xx, loc, converted, key);
    }
}
