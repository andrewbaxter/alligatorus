package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.eval.value.empty.ValueEmpty;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.source.TypeBundle;
import compilerxyz.main.eval.value.string.TypeStringConst;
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

        record FileOut(ImportRequest request) implements SpecOutcome {}
    }

    public static boolean resolvable(ExprContext xx, ImportRequest request) {
        return switch (xx.vx.ix.gx.sources.sourcesGet(request)) {
            case Result.Ok<Sources.SourceResolved, String> ok -> true;
            case Result.Err<Sources.SourceResolved, String> err -> false;
        };
    }

    public static EResult<SpecOutcome> compileRequest(ExprContext xx, QExprId loc, ImportRequest request) {
        var ix = xx.vx.ix;
        var gx = ix.gx;
        var abs = request.spec();
        var resolvedRes = gx.sources.sourcesGet(request);
        Result.Ok<Sources.SourceResolved, String> resolvedResOk;
        switch (resolvedRes) {
            case Result.Ok<Sources.SourceResolved, String> ok -> resolvedResOk = ok;
            case Result.Err<Sources.SourceResolved, String> err -> {
                switch (abs) {
                    case SourceSpecAbsolute.Local l -> {
                        var file = Path.of(l.path());
                        long mtime;
                        try {
                            mtime = Files.exists(file)
                                    ? Files.getLastModifiedTime(file).toMillis()
                                    : Compiles.LocalMeta.ABSENT;
                        } catch (IOException e) {
                            mtime = 0;
                        }
                        ix.localDataAdd(new Compiles.LocalMeta(l.path(), mtime));
                    }
                    case SourceSpecAbsolute.Remote r -> {}
                    case SourceSpecAbsolute.Virtual v -> {}
                }
                return EResult.errs(TList.of(ExprErr.importFailed(loc, abs, err.error())));
            }
        }
        var resolved = resolvedResOk.value();
        var importState = xx.importState;
        return switch (resolved) {
            case Sources.SourceResolved.Bundle b -> EResult.ok(new SpecOutcome.BundleOut(b.base()));
            case Sources.SourceResolved.File f -> EResult.ok(new SpecOutcome.FileOut(request));
            case Sources.SourceResolved.Module m -> {
                var compileId = new CompileId(importState, m.id());
                if (ix.compilePath.contains(compileId)) {
                    yield EResult.errs(TList.of(ExprErr.importFailed(loc, abs, "import cycle")));
                }
                var newPath = new TList<CompileId>(ix.compilePath.size());
                newPath.addAll(ix.compilePath);
                var compileRes = gx.compiles.compilesGetOrCompute(compileId, abs, () -> {
                    var module = SourceModuleToModule.sourceModuleToModule(m.id(), m.module());
                    var cir = CompileModule.compileModuleId(gx, importState, module, newPath, abs);
                    return new Compiles.CompileProduct(
                            cir.res(), m.local(), cir.deps(), cir.localDeps(), cir.localData());
                });
                yield EResult.ok(new SpecOutcome.ModuleOut(compileId, abs, compileRes));
            }
        };
    }

    public static EResult<CodeValue> outcomeValue(ExprContext xx, QExprId loc, SpecOutcome outcome) {
        return switch (outcome) {
            case SpecOutcome.BundleOut b ->
                EResult.ok(
                        new CodeValue(Code.none(loc), EvalOutcome.ofValue(new ValueEmpty(new TypeBundle(b.base())))));
            case SpecOutcome.ModuleOut m -> {
                xx.vx.ix.dependencyAdd(m.compileId());
                if (m.res().local()) xx.vx.ix.localDependencyAdd(m.compileId());
                var erb = new Erb(loc);
                Artifact artifact;
                switch (m.res().result()) {
                    case CompileResResult.Ok okRes -> {
                        if (okRes.artifact().optIsNone()) {
                            yield EResult.errs(
                                    TList.of(ExprErr.importFailed(loc, m.abs(), "the module yields no value")));
                        }
                        artifact = okRes.artifact().optUnwrap();
                    }
                    case CompileResResult.Err errRes -> {
                        yield EResult.errs(
                                TList.of(ExprErr.importFailed(loc, m.abs(), "the module has compile errors")));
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
            case SpecOutcome.FileOut f -> {
                var specKey = f.request().spec().sourceSpecAbsoluteSpecKey();
                xx.vx.ix.fileImportRequestPut(specKey, f.request());
                var scope = new Scope(xx.vx);
                for (var entry : Eval.bodyBuiltinScope(xx).entrySet())
                    scope.pushNamed(entry.getKey(), entry.getValue());
                var sx = new ExprContext(scope, xx.target, xx.vx, xx.importState, xx.currentExceptionType, xx.site);
                var fn = new Expr(
                        loc,
                        new Expr.Field(
                                new Expr(
                                        loc,
                                        new Expr.Field(
                                                new Expr(loc, new Expr.ScopeUse(constString(loc, Eval.KEY_BUILTINS))),
                                                constString(loc, "eval"))),
                                constString(loc, "import_file")));
                var call = new Expr(loc, new Expr.Call(fn, constString(loc, specKey)));
                var res = ConstEval.constEval(sx, call);
                if (res.hasErrors()) yield res.reerr();
                yield EResult.ok(res.requireValue("import file").cv());
            }
        };
    }

    private static Expr constString(QExprId loc, String value) {
        return new Expr(
                loc, new Expr.Lowered(new Expr.LoweredValue(new ValueObjectConst(new TypeStringConst(), value))));
    }
}
