package compilerxyz.main.eval.value.float_;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectFloatConst;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectFloatConstFloatConst implements AspectFloatConst {
    public static final AspectFloatConstFloatConst INSTANCE = new AspectFloatConstFloatConst();

    private AspectFloatConstFloatConst() {}

    @Override
    public double aspectFloatConstGet(Value value) {
        return MustCast.mustCast(
                        Number.class,
                        MustCast.mustCast(ValueObjectConst.class, value).data())
                .doubleValue();
    }
}
