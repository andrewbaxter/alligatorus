package compilerxyz.main.gen;

import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;

@BuiltinFull(uniqueId = 6613L, identityId = 4130L)
@BuiltinPath("eval.aspect_state")
public interface AspectState extends Aspect {
    Unique aspectStateId();
}
