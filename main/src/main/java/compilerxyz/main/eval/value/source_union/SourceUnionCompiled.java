package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class SourceUnionCompiled {
    public Opt<JavaClassCompiled> base = Opt.none();
    public Opt<TList<JavaClassCompiled>> variants = Opt.none();
    public Opt<JavaClassCompiled> constructor = Opt.none();
}
