package compilerxyz.main.eval.value.int_;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectInt;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectIntIntConst implements AspectInt {
    public static final AspectIntIntConst INSTANCE = new AspectIntIntConst();

    private AspectIntIntConst() {}

    @Override
    public long aspectIntGet(Value value) {
        return MustCast.mustCast(
                        Number.class,
                        MustCast.mustCast(ValueObjectConst.class, value).data())
                .longValue();
    }
}
