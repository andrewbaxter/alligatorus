package compilerxyz.main.eval.value.bool;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectBoolConst;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectBoolConstBoolConst implements AspectBoolConst {
    public static final AspectBoolConstBoolConst INSTANCE = new AspectBoolConstBoolConst();

    private AspectBoolConstBoolConst() {}

    @Override
    public boolean aspectBoolConstGet(Value value) {
        return MustCast.mustCast(
                Boolean.class, MustCast.mustCast(ValueObjectConst.class, value).data());
    }
}
