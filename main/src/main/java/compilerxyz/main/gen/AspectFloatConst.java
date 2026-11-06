package compilerxyz.main.gen;

import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;

@BuiltinFull(uniqueId = 1069L, identityId = 4069L)
@BuiltinPath("eval.aspect_float_const")
public interface AspectFloatConst extends Aspect {
    double aspectFloatConstGet(Value value);
}
