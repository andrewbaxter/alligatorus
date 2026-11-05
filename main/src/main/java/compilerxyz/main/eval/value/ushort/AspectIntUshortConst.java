package compilerxyz.main.eval.value.ushort;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectInt;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectIntUshortConst implements AspectInt {
    public static final AspectIntUshortConst INSTANCE = new AspectIntUshortConst();

    private AspectIntUshortConst() {}

    @Override
    public long aspectIntGet(Value value) {
        return MustCast.mustCast(
                        Number.class,
                        MustCast.mustCast(ValueObjectConst.class, value).data())
                .longValue();
    }
}
