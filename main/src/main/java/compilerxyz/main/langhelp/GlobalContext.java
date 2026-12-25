package compilerxyz.main.langhelp;

import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.CompileConfigRegistry;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.builtin.ExecNix;
import compilerxyz.main.eval.builtin.ExecSandboxes;
import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;

public final class GlobalContext {
    public final Artifacts artifacts;
    public final Compiles compiles;
    public final Sources sources;
    public final CompileConfigs compileConfigs;
    public final CompileConfigRegistry compileConfigRegistry = new CompileConfigRegistry();
    public final ImportCredentials importCredentials;
    public boolean captureBytecode;
    public final TOrderedMap<String, byte[]> capturedBytecode = new TOrderedMap<>();
    public final TOrderedMap<String, JavaClassCompiled> capturedCompiled = new TOrderedMap<>();
    public final ExecSandboxes execSandboxes = new ExecSandboxes();
    public final ExecNix execNix = new ExecNix(CacheReal.cacheDirDefault().resolve("nix-roots"));
    private final ThreadLocal<Opt<EvalContext>> evalRunning = ThreadLocal.withInitial(Opt::none);

    private GlobalContext(
            Sources sources,
            Artifacts artifacts,
            Compiles compiles,
            CompileConfigs compileConfigs,
            ImportCredentials importCredentials) {
        this.sources = sources;
        this.artifacts = artifacts;
        this.compiles = compiles;
        this.compileConfigs = compileConfigs;
        this.importCredentials = importCredentials;
    }

    public EvalContext evalRunning() {
        return evalRunning.get().optUnwrap();
    }

    public Opt<EvalContext> evalRunningSwap(Opt<EvalContext> next) {
        var previous = evalRunning.get();
        evalRunning.set(next);
        return previous;
    }

    public static GlobalContext newContext(
            Sources sources,
            Artifacts artifacts,
            Compiles compiles,
            CompileConfigs compileConfigs,
            ImportCredentials importCredentials) {
        return new GlobalContext(sources, artifacts, compiles, compileConfigs, importCredentials);
    }
}
