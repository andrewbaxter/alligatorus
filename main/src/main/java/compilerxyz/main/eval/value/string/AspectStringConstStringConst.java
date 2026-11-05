package compilerxyz.main.eval.value.string;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectStringConst;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectStringConstStringConst implements AspectStringConst {
    public static final AspectStringConstStringConst INSTANCE = new AspectStringConstStringConst();

    private AspectStringConstStringConst() {}

    @Override
    public String aspectStringConstGet(Value value) {
        return MustCast.mustCast(
                String.class, MustCast.mustCast(ValueObjectConst.class, value).data());
    }
}
