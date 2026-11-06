package compilerxyz.main.eval.value.ubyte;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.gen.AspectNumericDynamic;

public final class AspectNumericDynamicUbyteDynamic implements AspectNumericDynamic {
    public static final AspectNumericDynamicUbyteDynamic INSTANCE = new AspectNumericDynamicUbyteDynamic();

    private AspectNumericDynamicUbyteDynamic() {}

    @Override
    public NumericKind aspectNumericDynamicKind(ExprContext xx) {
        return NumericKind.UBYTE;
    }
}
