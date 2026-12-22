package compilerxyz.main.langhelp;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileModule;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.LogEntry;
import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class Compile {
    private Compile() {}

    public static Result<CompileResult, TList<ExprErr>> compile(
            GlobalContext gx, SourceSpecAbsolute entry, Sources.SourceResolved.Module lookup) {
        var rootCompileConfig = new CompileConfigId(0);
        var rootCompileId = new CompileId(rootCompileConfig, lookup.id());
        gx.compiles.compilesPrepare();
        var res = gx.compiles.compilesGetOrCompute(rootCompileId, entry, () -> {
            var module = SourceModuleToModule.sourceModuleToModule(lookup.id(), lookup.module());
            var cir = CompileModule.compileModuleId(gx, rootCompileConfig, module, new TList<>(), entry);
            return new Compiles.CompileProduct(
                    cir.res(),
                    lookup.local(),
                    cir.deps(),
                    cir.fetches(),
                    cir.localData(),
                    cir.binds(),
                    cir.sites(),
                    cir.trace());
        });

        var allErrors = gx.compiles.compilesErrors(rootCompileId);
        if (!allErrors.isEmpty()) {
            return Result.err(allErrors);
        }
        Opt<Artifact> artifact = switch (res.result()) {
            case CompileResResult.Ok compileResResult -> compileResResult.artifact();
            case CompileResResult.Err compileResResult ->
                throw new IllegalStateException("root compile errors not collected");
        };
        return Result.ok(new CompileResult(res.logs(), gx.capturedBytecode, gx.capturedCompiled, artifact));
    }

    public record CompileResult(
            TList<LogEntry> logs,
            TOrderedMap<String, byte[]> bytecode,
            TOrderedMap<String, JavaClassCompiled> compiled,
            Opt<Artifact> artifact) {}
}
