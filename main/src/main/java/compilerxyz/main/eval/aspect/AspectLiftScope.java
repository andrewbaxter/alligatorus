package compilerxyz.main.eval.aspect;

import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinFull(uniqueId = 6609L, lift = false)
public final class AspectLiftScope {
    final TList<Unique> inProgress = new TList<>();

    Opt<Type> culprit = Opt.none();
}
