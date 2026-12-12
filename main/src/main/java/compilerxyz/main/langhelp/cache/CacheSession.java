package compilerxyz.main.langhelp.cache;

import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileImportContext;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.util.function.Supplier;

public final class CacheSession implements Sources, Compiles, AutoCloseable {
    private final CacheReal cache;
    final TMap<CompileId, CacheReal.CompileSlot> compiles = new TMap<>();
    final TMap<String, CacheReal.SourceSlot> sources = new TMap<>();

    CacheSession(CacheReal cache) {
        this.cache = cache;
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
    public void compilesPrepare() {
        cache.compilesPrepare();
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
    public Opt<CompileImportContext> compilesRunning() {
        return cache.compilesRunning();
    }

    @Override
    public Opt<CompileImportContext> compilesRunningSwap(Opt<CompileImportContext> running) {
        return cache.compilesRunningSwap(running);
    }

    @Override
    public void close() {
        cache.cacheSessionClose(this);
    }
}
