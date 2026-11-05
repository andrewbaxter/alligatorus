package compilerxyz.main.eval.value.byte_;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectInt;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectIntByteConst implements AspectInt {
    public static final AspectIntByteConst INSTANCE = new AspectIntByteConst();

    private AspectIntByteConst() {}

    @Override
    public long aspectIntGet(Value value) {
        return MustCast.mustCast(
                        Number.class,
                        MustCast.mustCast(ValueObjectConst.class, value).data())
                .longValue();
    }
}
