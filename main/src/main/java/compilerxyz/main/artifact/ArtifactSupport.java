package compilerxyz.main.artifact;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class ArtifactSupport {
    private ArtifactSupport() {}

    @BuiltinPath(value = "eval.artifact_import", scopeId = 5064L)
    public static EResult<Object> importArtifact(ExprContext xx, QExprId loc, Artifact artifact) {
        var scope = xx.vx.ix.artifactImportScope;
        scope.depth++;
        try {
            Opt<ArtifactIdSource> id;
            ArtifactBody body;
            switch (artifact) {
                case Artifact.Inline artifactVariant -> {
                    id = Opt.none();
                    body = artifactVariant.body();
                }
                case Artifact.Ref artifactVariant -> {
                    id = Opt.some(artifactVariant.id());
                    var imported = scope.imported.getOpt(artifactVariant.id());
                    if (imported.optIsSome()) {
                        return EResult.ok(imported.optUnwrap());
                    }
                    body = artifactBody(xx, artifactVariant.id());
                }
            }
            var imported = importArtifactBody(xx, loc, id, body);
            switch (imported) {
                case EResult.Ok<Object> result -> {
                    if (id.optIsSome() && scope.imported.getOpt(id.optUnwrap()).optIsNone()) {
                        scope.imported.put(id.optUnwrap(), result.value());
                    }
                }
                case EResult.Failed<Object> result -> {}
            }
            return imported;
        } finally {
            scope.depth--;
        }
    }

    @BuiltinPath(value = "eval.artifact_import_early", scopeId = 5078L)
    public static void artifactImportEarly(ExprContext xx, ArtifactIdSource id, Object value) {
        var scope = xx.vx.ix.artifactImportScope;
        if (scope.depth == 0) {
            throw new IllegalStateException("artifact_import_early: no artifact import is running");
        }
        scope.imported.put(id, value);
    }

    private static ArtifactBody artifactBody(ExprContext xx, ArtifactIdSource id) {
        var got = xx.vx.ix.artifacts.artifactsGet(id);
        if (got.optIsNone()) throw new CacheDamaged("Unknown artifact: " + id);
        return got.optUnwrap();
    }

    public static EResult<ArtifactExporter> importExporter(ExprContext xx, QExprId loc, Artifact exporter) {
        return switch (importArtifact(xx, loc, exporter)) {
            case EResult.Ok<Object> result -> EResult.ok(MustCast.mustCast(ArtifactExporter.class, result.value()));
            case EResult.Failed<Object> result -> result.failedReerr();
        };
    }

    private static EResult<Object> importArtifactBody(
            ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, ArtifactBody body) {
        ArtifactExporter exporter = null;
        ArtifactBodyExporter bex = body.exporter();
        switch (bex) {
            case ArtifactBodyExporter.Root artifactBodyExporter -> {
                exporter = ExporterRoot.ROOT;
            }
            case ArtifactBodyExporter.Body artifactBodyExporter -> {
                switch (importArtifactBody(xx, loc, Opt.none(), artifactBodyExporter.inner())) {
                    case EResult.Ok<Object> result ->
                        exporter = MustCast.mustCast(ArtifactExporter.class, result.value());
                    case EResult.Failed<Object> result -> {
                        return result.failedReerr();
                    }
                }
            }
            case ArtifactBodyExporter.SourceRef artifactBodyExporter -> {
                Object exporterAny;
                var imported = xx.vx.ix.artifactImportScope.imported.getOpt(artifactBodyExporter.id());
                if (imported.optIsSome()) {
                    exporterAny = imported.optUnwrap();
                } else {
                    switch (importArtifactBody(
                            xx,
                            loc,
                            Opt.some(artifactBodyExporter.id()),
                            artifactBody(xx, artifactBodyExporter.id()))) {
                        case EResult.Ok<Object> result -> exporterAny = result.value();
                        case EResult.Failed<Object> result -> {
                            return result.failedReerr();
                        }
                    }
                }
                exporter = MustCast.mustCast(ArtifactExporter.class, exporterAny);
            }
        }
        return exporter.artifactExporterImportFromData(xx, loc, id, body.data());
    }

    public static EResult<Artifact> implExportIndependentArtifact(
            ExprContext xx, ArtifactIdHolder cell, Supplier<EResult<ArtifactBody>> produce) {
        if (cell.id().optIsSome()) {
            return EResult.ok(new Artifact.Ref(cell.id().optUnwrap()));
        }
        var artifacts = xx.vx.ix.artifacts;
        var id = artifacts.artifactsReserveId(xx.vx.ix.compileId());
        cell.set(id);
        return switch (produce.get()) {
            case EResult.Ok<ArtifactBody> result -> {
                artifacts.artifactsSet(id, result.value());
                yield EResult.ok(new Artifact.Ref(id));
            }
            case EResult.Failed<ArtifactBody> result -> {
                cell.clear();
                yield result.failedReerr();
            }
        };
    }

    public static EResult<Artifact> implExportIndependentData(
            ExprContext xx, Object host, Supplier<EResult<ArtifactBody>> produce) {
        var ids = xx.vx.ix.artifactImportScope.dataIds;
        var existing = ids.getOpt(host);
        if (existing.optIsSome()) return EResult.ok(new Artifact.Ref(existing.optUnwrap()));
        var artifacts = xx.vx.ix.artifacts;
        var id = artifacts.artifactsReserveId(xx.vx.ix.compileId());
        ids.put(host, id);
        return switch (produce.get()) {
            case EResult.Ok<ArtifactBody> result -> {
                artifacts.artifactsSet(id, result.value());
                yield EResult.ok(new Artifact.Ref(id));
            }
            case EResult.Failed<ArtifactBody> result -> {
                ids.remove(host);
                yield result.failedReerr();
            }
        };
    }

    public static <H> EResult<Object> implImportIndependentData(
            ExprContext xx,
            QExprId loc,
            Opt<ArtifactIdSource> id,
            Supplier<EResult<H>> create,
            BiConsumer<H, Erb> fill) {
        if (id.optIsNone()) return EResult.err(loc, "constant container data requires an artifact id to deserialize");
        H host;
        switch (create.get()) {
            case EResult.Ok<H> result -> host = result.value();
            case EResult.Failed<H> result -> {
                return result.failedReerr();
            }
        }
        var scope = xx.vx.ix.artifactImportScope;
        scope.imported.put(id.optUnwrap(), host);
        scope.dataIds.put(host, id.optUnwrap());
        var erb = new Erb(loc);
        fill.accept(host, erb);
        if (!erb.errors().isEmpty()) {
            scope.imported.remove(id.optUnwrap());
            scope.dataIds.remove(host);
            return EResult.errs(erb.errors());
        }
        return EResult.ok(host);
    }

    public static <T> EResult<Object> implImportIndependentArtifact(
            ExprContext xx,
            QExprId loc,
            ArtifactIdSource id,
            JsonValue data,
            Function<JsonValue, Result<T, String>> deserialize,
            Function<T, Result<ImportIndependentResult, String>> create) {
        var deser = deserialize.apply(data);
        T payload;
        switch (deser) {
            case Result.Err<T, String> result -> {
                return EResult.err(loc, result.error());
            }
            case Result.Ok<T, String> result -> payload = result.value();
        }
        var created = create.apply(payload);
        ImportIndependentResult triple;
        switch (created) {
            case Result.Err<ImportIndependentResult, String> result -> {
                return EResult.err(loc, result.error());
            }
            case Result.Ok<ImportIndependentResult, String> result -> triple = result.value();
        }
        if (triple.early().optIsSome()) {
            xx.vx.ix.artifactImportScope.imported.put(id, triple.early().optUnwrap());
        }
        var erb = new Erb(loc);
        for (var dep : triple.dependencies()) {
            erb.mustDrain(importArtifact(xx, loc, dep));
        }
        var value = triple.finalizer().finalizerRun(xx, loc);
        xx.vx.ix.artifactImportScope.imported.put(id, value);
        return erb.result(value);
    }

    public static EResult<Object> independentFinalizeImportArtifact(ExprContext xx, QExprId loc, Artifact artifact) {
        return switch (artifact) {
            case Artifact.Ref artifactVariant -> EResult.ok(lookupRef(xx, artifactVariant.id()));
            case Artifact.Inline artifactVariant -> walkBody(xx, loc, artifactVariant.body());
        };
    }

    public static EResult<Type> independentFinalizeImportTypeArtifact(ExprContext xx, QExprId loc, Artifact artifact) {
        return switch (independentFinalizeImportArtifact(xx, loc, artifact)) {
            case EResult.Ok<Object> result -> EResult.ok(MustCast.mustCast(Type.class, result.value()));
            case EResult.Failed<Object> result -> result.failedReerr();
        };
    }

    private static Object lookupRef(ExprContext xx, ArtifactIdSource id) {
        var imported = xx.vx.ix.artifactImportScope.imported.getOpt(id);
        if (imported.optIsNone()) {
            throw new IllegalStateException(
                    "independentFinalizeImportArtifact: artifact " + id + " was not imported as a dependency");
        }
        return imported.optUnwrap();
    }

    private static EResult<Object> walkBody(ExprContext xx, QExprId loc, ArtifactBody body) {
        return switch (body.exporter()) {
            case ArtifactBodyExporter.Root artifactBodyExporter ->
                failedAsErrs(ExporterRoot.ROOT.artifactExporterImportFromData(xx, loc, Opt.none(), body.data()));
            case ArtifactBodyExporter.Body artifactBodyExporter ->
                switch (walkBody(xx, loc, artifactBodyExporter.inner())) {
                    case EResult.Ok<Object> result -> {
                        var exporter = MustCast.mustCast(ArtifactExporter.class, result.value());
                        yield failedAsErrs(exporter.artifactExporterImportFromData(xx, loc, Opt.none(), body.data()));
                    }
                    case EResult.Failed<Object> result -> result.failedReerr();
                };
            case ArtifactBodyExporter.SourceRef artifactBodyExporter -> {
                var exporter = MustCast.mustCast(ArtifactExporter.class, lookupRef(xx, artifactBodyExporter.id()));
                yield failedAsErrs(exporter.artifactExporterImportFromData(xx, loc, Opt.none(), body.data()));
            }
        };
    }

    private static EResult<Object> failedAsErrs(EResult<Object> res) {
        return switch (res) {
            case EResult.Ok<Object> result -> result;
            case EResult.Failed<Object> result -> result.failedReerr();
        };
    }

    @BuiltinFull(uniqueId = 6413L)
    public static final class ArtifactIdHolder {
        private Opt<ArtifactIdSource> id = Opt.none();

        public Opt<ArtifactIdSource> id() {
            return id;
        }

        public void set(ArtifactIdSource id) {
            this.id = Opt.some(id);
        }

        public void clear() {
            this.id = Opt.none();
        }
    }

    public record ImportIndependentResult(Opt<Object> early, TList<Artifact> dependencies, Finalizer finalizer) {
        @FunctionalInterface
        public interface Finalizer {
            Object finalizerRun(ExprContext xx, QExprId loc);
        }
    }
}
