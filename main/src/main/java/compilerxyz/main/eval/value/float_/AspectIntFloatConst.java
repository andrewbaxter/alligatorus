package compilerxyz.main.eval.value.float_;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectInt;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectIntFloatConst implements AspectInt {
    public static final AspectIntFloatConst INSTANCE = new AspectIntFloatConst();

    private AspectIntFloatConst() {}

    @Override
    public long aspectIntGet(Value value) {
        return MustCast.mustCast(
                        Number.class,
                        MustCast.mustCast(ValueObjectConst.class, value).data())
                .longValue();
    }
}
