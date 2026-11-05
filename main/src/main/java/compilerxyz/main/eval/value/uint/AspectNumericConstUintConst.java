package compilerxyz.main.eval.value.uint;

import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectNumericConst;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectNumericConstUintConst implements AspectNumericConst {
    public static final AspectNumericConstUintConst INSTANCE = new AspectNumericConstUintConst();

    private AspectNumericConstUintConst() {}

    @Override
    public Number aspectNumericConstGet(Value value) {
        return MustCast.mustCast(
                Number.class, MustCast.mustCast(ValueObjectConst.class, value).data());
    }

    @Override
    public NumericKind aspectNumericConstKind() {
        return NumericKind.UINT;
    }
}
