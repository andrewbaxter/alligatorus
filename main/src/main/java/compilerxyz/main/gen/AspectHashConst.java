package compilerxyz.main.gen;

import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.syntax.HashValue;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 1120L, identityId = 4120L)
public interface AspectHashConst extends Aspect {
    HashValue aspectHashConstGet(Value value);
}
