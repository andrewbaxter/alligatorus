package compilerxyz.main.eval.value.long_;

import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectNumericConst;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectNumericConstLongConst implements AspectNumericConst {
    public static final AspectNumericConstLongConst INSTANCE = new AspectNumericConstLongConst();

    private AspectNumericConstLongConst() {}

    @Override
    public Number aspectNumericConstGet(Value value) {
        return MustCast.mustCast(
                Number.class, MustCast.mustCast(ValueObjectConst.class, value).data());
    }

    @Override
    public NumericKind aspectNumericConstKind() {
        return NumericKind.LONG;
    }
}
