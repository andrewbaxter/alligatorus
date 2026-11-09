package compilerxyz.main.eval.value.ubyte;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;

public final class AspectFieldUbyteConst implements AspectField {
    public static final AspectFieldUbyteConst INSTANCE = new AspectFieldUbyteConst();

    private AspectFieldUbyteConst() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var dyn = new TypeUbyteDynamic();
        var convertedRes = Numerics.castTo(xx, loc, self, NumericKind.UBYTE, dyn);
        if (convertedRes.hasErrors()) return convertedRes.reerr();
        return GenAspectField.getMaybe(xx, dyn)
                .optUnwrap()
                .aspectFieldField(xx, loc, convertedRes.requireValue("TypeUbyteConst::field cast"), key);
    }
}
