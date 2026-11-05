package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectType;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;

public record AspectTypeObjectConst(TypeObjectConst type) implements AspectType {

    @Override
    public Type aspectTypeType(Value value) {
        if (type.meta().lift() == ObjectLiftKind.SELF) return MustCast.mustCast(Type.class, value);
        return MustCast.mustCast(
                Type.class, MustCast.mustCast(ValueObjectConst.class, value).data());
    }
}
