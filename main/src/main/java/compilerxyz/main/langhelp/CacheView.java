package compilerxyz.main.langhelp;

import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;

public interface CacheView extends Artifacts {
    TList<CompileId> cacheViewUnitsOf(SourceId source);

    Opt<CompileRes> cacheViewCompile(CompileId id);

    Opt<TList<TraceEntry>> cacheViewTrace(CompileId id);

    TList<CompileId> cacheViewTraceUnits();

    TList<CompileId> cacheViewDependencies(CompileId id);

    SourceId cacheViewSourceId(SourceSpecAbsolute spec);

    Opt<SourceSpecAbsolute> cacheViewSourceSpec(SourceId id);

    Result<String, String> cacheViewSourceText(SourceSpecAbsolute spec);

    TList<SourceId> cacheViewInvalidatePaths(TList<String> paths);

    void cacheViewPrepare();

    Result<CompileId, String> cacheViewCompileRoot(String path);

    void cacheViewRootForget(String path);

    Result<CacheReal.UniverseFacts, String> cacheViewUniverseFacts(String universe);

    CacheReal.CacheCollected cacheViewCollect();
}
