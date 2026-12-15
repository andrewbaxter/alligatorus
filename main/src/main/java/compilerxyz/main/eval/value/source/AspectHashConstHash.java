package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectHashConst;
import compilerxyz.main.gen.Value;
import compilerxyz.main.syntax.HashValue;
import compilerxyz.prelude.util.MustCast;

public final class AspectHashConstHash implements AspectHashConst {
    public static final AspectHashConstHash INSTANCE = new AspectHashConstHash();

    private AspectHashConstHash() {}

    @Override
    public HashValue aspectHashConstGet(Value value) {
        return MustCast.mustCast(
                HashValue.class,
                MustCast.mustCast(ValueObjectConst.class, value).data());
    }
}
