package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectType;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public final class AspectTypeSourceObjectConst implements AspectType {
    public static final AspectTypeSourceObjectConst INSTANCE = new AspectTypeSourceObjectConst();

    private AspectTypeSourceObjectConst() {}

    @Override
    public Type aspectTypeType(Value value) {
        var t = MustCast.mustCast(
                Type.class, MustCast.mustCast(ValueObjectConst.class, value).data());
        return t;
    }
}
