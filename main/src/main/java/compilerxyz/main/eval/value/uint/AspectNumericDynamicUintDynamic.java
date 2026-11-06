package compilerxyz.main.eval.value.uint;

import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.gen.AspectNumericDynamic;

public final class AspectNumericDynamicUintDynamic implements AspectNumericDynamic {
    public static final AspectNumericDynamicUintDynamic INSTANCE = new AspectNumericDynamicUintDynamic();

    private AspectNumericDynamicUintDynamic() {}

    @Override
    public NumericKind aspectNumericDynamicKind(ExprContext xx) {
        return NumericKind.UINT;
    }
}
