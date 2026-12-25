package compilerxyz.main.langhelp;

import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.eval.CompileConfigRegistry;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileModule;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;

public final class CacheViewLocal implements CacheView {
    private final CacheReal cache;
    private final CacheClient client;
    private final ImportCredentials importCredentials;
    private final TMap<String, CacheSession> roots = new TMap<>();

    public CacheViewLocal(CacheReal cache, CacheClient client, ImportCredentials importCredentials) {
        this.cache = cache;
        this.client = client;
        this.importCredentials = importCredentials;
    }

    @Override
    public Opt<ArtifactBody> artifactsGet(ArtifactIdSource id) {
        return cache.artifactsGet(id);
    }

    @Override
    public void artifactsSet(ArtifactIdSource id, ArtifactBody body) {
        cache.artifactsSet(id, body);
    }

    @Override
    public TList<CompileId> cacheViewUnitsOf(SourceId source) {
        return cache.compilesUnitsOf(source);
    }

    @Override
    public Opt<CompileRes> cacheViewCompile(CompileId id) {
        return cache.compilesGet(id);
    }

    @Override
    public Opt<TList<TraceEntry>> cacheViewTrace(CompileId id) {
        return cache.compilesTraceGet(id);
    }

    @Override
    public TList<CompileId> cacheViewTraceUnits() {
        return cache.compilesTraceUnits();
    }

    @Override
    public TList<CompileId> cacheViewDependencies(CompileId id) {
        return cache.compilesDependencies(id);
    }

    @Override
    public SourceId cacheViewSourceId(SourceSpecAbsolute spec) {
        return cache.sourcesIdFor(client, spec);
    }

    @Override
    public Opt<SourceSpecAbsolute> cacheViewSourceSpec(SourceId id) {
        return cache.sourcesSpecOf(id);
    }

    @Override
    public Result<String, String> cacheViewSourceText(SourceSpecAbsolute spec) {
        return cache.sourcesGetText(client, spec);
    }

    @Override
    public TList<SourceId> cacheViewInvalidatePaths(TList<String> paths) {
        return cache.compilesInvalidatePaths(client, paths);
    }

    @Override
    public void cacheViewPrepare() {
        cache.compilesPrepare(client);
    }

    @Override
    public Result<CompileId, String> cacheViewCompileRoot(String path) {
        var repaired = false;
        while (true) {
            var session = cache.cacheSession(client);
            var spec = new SourceSpecAbsolute.Local(path);
            Sources.SourceResolved.Module module;
            switch (session.sourcesGet(ImportRequest.plain(spec))) {
                case Result.Err<Sources.SourceResolved, String> result -> {
                    session.close();
                    cacheViewRootForget(path);
                    return Result.err(result.error());
                }
                case Result.Ok<Sources.SourceResolved, String> result -> {
                    switch (result.value()) {
                        case Sources.SourceResolved.Module resolved -> module = resolved;
                        case Sources.SourceResolved.Bundle resolved -> {
                            session.close();
                            cacheViewRootForget(path);
                            return Result.err("module path resolved to a bundle: " + path);
                        }
                    }
                }
            }
            var rootId = new CompileId(CompileConfigRegistry.ROOT, module.id());
            var gx = GlobalContext.newContext(session, cache, session, cache, importCredentials);
            try {
                session.compilesGetOrCompute(
                        rootId,
                        spec,
                        () -> CompileModule.compileModuleProduct(
                                gx, CompileConfigRegistry.ROOT, module, new TList<>(), spec));
            } catch (CacheDamaged e) {
                session.close();
                if (repaired) throw e;
                repaired = true;
                System.err.println("cache damaged (" + e.getMessage() + "): cleared, rebuilding");
                cache.cacheClear();
                continue;
            }
            cacheViewRootForget(path);
            roots.put(path, session);
            return Result.ok(rootId);
        }
    }

    @Override
    public void cacheViewRootForget(String path) {
        var prior = roots.getOpt(path);
        if (prior.optIsNone()) return;
        roots.remove(path);
        prior.optUnwrap().close();
    }

    @Override
    public Result<CacheReal.UniverseFacts, String> cacheViewUniverseFacts(String universe) {
        return cache.universeLocked(universe, () -> cache.universeFacts(universe));
    }

    @Override
    public CacheReal.CacheCollected cacheViewCollect() {
        return cache.cacheCollect();
    }
}
