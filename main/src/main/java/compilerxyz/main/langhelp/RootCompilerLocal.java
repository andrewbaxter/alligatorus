package compilerxyz.main.langhelp;

import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.CompileConfigRegistry;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;

public final class RootCompilerLocal implements RootCompiler {
    private final CacheReal cache;
    private final ImportCredentials importCredentials;
    private Opt<CacheReal.UniverseRun> universeRun = Opt.none();

    public RootCompilerLocal(CacheReal cache, ImportCredentials importCredentials) {
        this.cache = cache;
        this.importCredentials = importCredentials;
    }

    @Override
    public Result<Compile.CompileResult, TList<MainError>> rootCompilerCompile(String path) {
        try (var session = cache.cacheSession(CacheClient.local())) {
            try {
                return compileOnce(session, path);
            } catch (CacheDamaged e) {
                System.err.println("cache damaged (" + e.getMessage() + "): cleared, rebuilding");
                cache.cacheClear();
                return compileOnce(session, path);
            }
        }
    }

    private Result<Compile.CompileResult, TList<MainError>> compileOnce(CacheSession session, String path) {
        var gx = GlobalContext.newContext(session, cache, session, cache, importCredentials);
        var entry = new SourceSpecAbsolute.Local(path);
        Sources.SourceResolved.Module module;
        switch (gx.sources.sourcesGet(ImportRequest.plain(entry))) {
            case Result.Err<Sources.SourceResolved, String> result -> {
                return Result.err(TList.of(new MainError(Opt.none(), TList.of(result.error()))));
            }
            case Result.Ok<Sources.SourceResolved, String> result -> {
                switch (result.value()) {
                    case Sources.SourceResolved.Module sourceResolved -> module = sourceResolved;
                    case Sources.SourceResolved.Bundle sourceResolved -> {
                        return Result.err(TList.of(new MainError(
                                Opt.none(), TList.of("entry point must be a source file, not a bundle: " + path))));
                    }
                }
            }
        }
        if (universeRun.optIsSome()) {
            cache.universeRoot(universeRun.optUnwrap(), new CompileId(CompileConfigRegistry.ROOT, module.id()));
        }
        return switch (Compile.compile(gx, entry, module)) {
            case Result.Ok<Compile.CompileResult, TList<ExprErr>> result -> Result.ok(result.value());
            case Result.Err<Compile.CompileResult, TList<ExprErr>> result ->
                Result.err(MainError.fromExprErrs(result.error()));
        };
    }

    @Override
    public Artifacts rootCompilerArtifacts() {
        return cache;
    }

    @Override
    public Opt<SourceSpecAbsolute> rootCompilerSourceName(SourceId id) {
        return cache.sourcesSpecOf(id);
    }

    @Override
    public void rootCompilerUniverseBegin(String universe) {
        universeRun = Opt.some(cache.universeBegin(universe));
    }

    @Override
    public void rootCompilerUniverseComplete() {
        if (universeRun.optIsSome()) cache.universeComplete(universeRun.optUnwrap());
        universeRun = Opt.none();
    }

    @Override
    public CacheView rootCompilerView() {
        return new CacheViewLocal(cache, CacheClient.local(), importCredentials);
    }

    @Override
    public void close() {
        cache.close();
    }
}
