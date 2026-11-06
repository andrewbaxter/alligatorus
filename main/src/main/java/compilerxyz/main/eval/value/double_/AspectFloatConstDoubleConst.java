package compilerxyz.main.eval.value.double_;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectFloatConst;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectFloatConstDoubleConst implements AspectFloatConst {
    public static final AspectFloatConstDoubleConst INSTANCE = new AspectFloatConstDoubleConst();

    private AspectFloatConstDoubleConst() {}

    @Override
    public double aspectFloatConstGet(Value value) {
        return MustCast.mustCast(
                        Number.class,
                        MustCast.mustCast(ValueObjectConst.class, value).data())
                .doubleValue();
    }
}
