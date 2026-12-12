package compilerxyz.main.langhelp;

import compilerxyz.main.eval.BindSite;
import compilerxyz.main.eval.BindUse;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileImportContext;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.SiteRecords;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.util.function.Supplier;

public interface Compiles {
    void compilesPrepare();

    CompileRes compilesGetOrCompute(CompileId id, SourceSpecAbsolute spec, Supplier<CompileProduct> compute);

    TList<ExprErr> compilesErrors(CompileId root);

    Opt<CompileImportContext> compilesRunning();

    Opt<CompileImportContext> compilesRunningSwap(Opt<CompileImportContext> running);

    record CompileProduct(
            CompileRes res,
            Opt<LocalMeta> local,
            TList<CompileId> deps,
            TList<RemoteOrigin> fetches,
            TList<LocalMeta> localData,
            TMap<BindSite, BindUse> binds,
            SiteRecords sites) {}

    record LocalMeta(String path, long timestampMs) {
        public static final long ABSENT = -1;
    }
}
