package compilerxyz.main.eval.value.byte_;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;

public final class AspectFieldByteConst implements AspectField {
    public static final AspectFieldByteConst INSTANCE = new AspectFieldByteConst();

    private AspectFieldByteConst() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var dyn = new TypeByteDynamic();
        CodeValue converted;
        switch (Numerics.castTo(xx, loc, self, NumericKind.BYTE, dyn)) {
            case EResult.Ok<CodeValue> result -> converted = result.value();
            case EResult.Failed<CodeValue> result -> {
                return result.failedReerr();
            }
        }
        return GenAspectField.getMaybe(xx, dyn).optUnwrap().aspectFieldField(xx, loc, converted, key);
    }
}
