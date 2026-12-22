package compilerxyz.main.artifact;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.AspectArtifact;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.Value;

public final class Exporters {
    private Exporters() {}

    public static EResult<Artifact> exportType(ExprContext xx, QExprId loc, Type type) {
        var exporter = type.typeArtifactExporter(xx);
        if (exporter.optIsNone()) return EResult.err(loc, "type " + type.typeDesc() + " is not exportable");
        return exporter.optUnwrap().artifactExporterExport(xx, loc, type);
    }

    public static EResult<Artifact> exportValue(ExprContext xx, QExprId loc, Value value) {
        var exporter = value.valueArtifactExporter(xx);
        if (exporter.optIsNone()) {
            return EResult.err(loc, "value of type " + value.valueType().typeDesc() + " is not exportable");
        }
        return exporter.optUnwrap().artifactExporterExport(xx, loc, value);
    }

    public static EResult<Artifact> exportData(ExprContext xx, QExprId loc, Type type, Object data) {
        return switch (exporterOfType(xx, loc, type)) {
            case EResult.Ok<ArtifactExporter> result -> result.value().artifactExporterExport(xx, loc, data);
            case EResult.Failed<ArtifactExporter> result -> result.failedReerr();
        };
    }

    public static EResult<ArtifactExporter> exporterOfType(ExprContext xx, QExprId loc, Type type) {
        return switch (GenAspectArtifact.get(xx, loc, TypeForms.registerForm(xx, type))) {
            case EResult.Ok<AspectArtifact> result -> EResult.ok(result.value().aspectArtifactExporter());
            case EResult.Failed<AspectArtifact> result -> result.failedReerr();
        };
    }
}
