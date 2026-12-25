package compilerxyz.main.langhelp.cache;

import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.util.function.Supplier;

public final class CacheSession implements Sources, Compiles, AutoCloseable {
    private final CacheReal cache;
    final CacheClient client;
    final TMap<CompileId, CacheReal.CompileSlot> compiles = new TMap<>();
    final TMap<String, CacheReal.SourceSlot> sources = new TMap<>();

    CacheSession(CacheReal cache, CacheClient client) {
        this.cache = cache;
        this.client = client;
    }

    @Override
    public Result<SourceResolved, String> sourcesGet(ImportRequest request) {
        return cache.sourcesGet(this, request);
    }

    @Override
    public Result<SourceData, String> sourcesGetData(ImportRequest request) {
        return cache.sourcesGetData(this, request);
    }

    @Override
    public Compiles.LocalMeta sourcesLocalMeta(String path) {
        return cache.sourcesLocalMeta(this, path);
    }

    @Override
    public void compilesPrepare() {
        cache.compilesPrepare(client);
    }

    @Override
    public CompileRes compilesGetOrCompute(CompileId id, SourceSpecAbsolute spec, Supplier<CompileProduct> compute) {
        return cache.compilesGetOrCompute(this, id, spec, compute);
    }

    @Override
    public TList<ExprErr> compilesErrors(CompileId root) {
        return cache.compilesErrors(this, root);
    }

    @Override
    public void close() {
        cache.cacheSessionClose(this);
    }
}
