package compilerxyz.main.eval.value.short_;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectInt;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectIntShortConst implements AspectInt {
    public static final AspectIntShortConst INSTANCE = new AspectIntShortConst();

    private AspectIntShortConst() {}

    @Override
    public long aspectIntGet(Value value) {
        return MustCast.mustCast(
                        Number.class,
                        MustCast.mustCast(ValueObjectConst.class, value).data())
                .longValue();
    }
}
