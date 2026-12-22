package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.eval.value.empty.ValueEmpty;
import compilerxyz.main.eval.value.source.TypeBundle;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.Value;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.SourceModuleToModule;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ImportRun {
    private ImportRun() {}

    public sealed interface SpecOutcome {
        record BundleOut(SourceSpecAbsolute base) implements SpecOutcome {}

        record ModuleOut(CompileId compileId, SourceSpecAbsolute abs, CompileRes res) implements SpecOutcome {}

        record Missing(SourceSpecAbsolute abs, String reason) implements SpecOutcome {}
    }

    public static EResult<SpecOutcome> compileRequest(ExprContext xx, QExprId loc, ImportRequest request) {
        var ix = xx.vx.ix;
        var gx = ix.gx;
        var abs = request.spec();
        ix.fetchNote(abs);
        var resolvedRes = gx.sources.sourcesGet(request);
        Result.Ok<Sources.SourceResolved, String> resolvedResOk;
        switch (resolvedRes) {
            case Result.Ok<Sources.SourceResolved, String> result -> resolvedResOk = result;
            case Result.Err<Sources.SourceResolved, String> result -> {
                localUnresolvedNote(ix, abs);
                return EResult.ok(new SpecOutcome.Missing(abs, result.error()));
            }
        }
        var resolved = resolvedResOk.value();
        var compileConfig = xx.compileConfig;
        return switch (resolved) {
            case Sources.SourceResolved.Bundle sourceResolved ->
                EResult.ok(new SpecOutcome.BundleOut(sourceResolved.base()));
            case Sources.SourceResolved.Module sourceResolved -> {
                var compileId = new CompileId(compileConfig, sourceResolved.id());
                if (ix.compilePath.contains(compileId)) {
                    yield EResult.errs(TList.of(ExprErr.importFailed(loc, abs, "import cycle")));
                }
                var newPath = new TList<CompileId>(ix.compilePath.size());
                newPath.addAll(ix.compilePath);
                var compileRes = gx.compiles.compilesGetOrCompute(compileId, abs, () -> {
                    var module =
                            SourceModuleToModule.sourceModuleToModule(sourceResolved.id(), sourceResolved.module());
                    var cir = CompileModule.compileModuleId(gx, compileConfig, module, newPath, abs);
                    return new Compiles.CompileProduct(
                            cir.res(),
                            sourceResolved.local(),
                            cir.deps(),
                            cir.fetches(),
                            cir.localData(),
                            cir.binds(),
                            cir.sites(),
                            cir.trace());
                });
                yield EResult.ok(new SpecOutcome.ModuleOut(compileId, abs, compileRes));
            }
        };
    }

    public static void localUnresolvedNote(CompileImportContext ix, SourceSpecAbsolute abs) {
        switch (abs) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> {
                var file = Path.of(sourceSpecAbsolute.path());
                long mtime;
                try {
                    mtime = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : Compiles.LocalMeta.ABSENT;
                } catch (IOException e) {
                    mtime = 0;
                }
                ix.localDataAdd(new Compiles.LocalMeta(sourceSpecAbsolute.path(), mtime));
            }
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> {}
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {}
        }
    }

    public static EResult<CodeValue> outcomeValue(ExprContext xx, QExprId loc, SpecOutcome outcome) {
        return switch (outcome) {
            case SpecOutcome.Missing specOutcome ->
                EResult.errs(TList.of(ExprErr.importFailed(loc, specOutcome.abs(), specOutcome.reason())));
            case SpecOutcome.BundleOut specOutcome ->
                EResult.ok(new CodeValue(
                        Code.none(loc), EvalOutcome.ofValue(new ValueEmpty(new TypeBundle(specOutcome.base())))));
            case SpecOutcome.ModuleOut specOutcome -> {
                xx.vx.ix.dependencyAdd(specOutcome.compileId());
                if (specOutcome.res().local()) xx.vx.ix.localDependencyAdd(specOutcome.compileId());
                var erb = new Erb(loc);
                Artifact artifact;
                switch (specOutcome.res().result()) {
                    case CompileResResult.Ok compileResResult -> {
                        if (compileResResult.artifact().optIsNone()) {
                            yield EResult.errs(TList.of(
                                    ExprErr.importFailed(loc, specOutcome.abs(), "the module yields no value")));
                        }
                        artifact = compileResResult.artifact().optUnwrap();
                    }
                    case CompileResResult.Err compileResResult -> {
                        yield EResult.errs(TList.of(
                                ExprErr.importFailed(loc, specOutcome.abs(), "the module has compile errors")));
                    }
                }
                var exporterRes = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, artifact));
                if (exporterRes.optIsNone()) yield EResult.errs(erb.errors());
                var value = MustCast.mustCast(Value.class, exporterRes.optUnwrap());
                var cv = new CodeValue(Code.none(loc), EvalOutcome.ofValue(value));
                var valueType = value.valueType();
                var pdRes = erb.mustEr(GenAspectPostDeserialize.get(xx, loc, valueType));
                if (pdRes.optIsNone()) yield EResult.errs(erb.errors());
                var finalRes = erb.mustErCv(pdRes.optUnwrap().aspectPostDeserializePostDeserialize(xx, loc, cv));
                if (finalRes.optIsNone()) yield EResult.errs(erb.errors());
                yield EResult.ok(finalRes.optUnwrap());
            }
        };
    }
}
