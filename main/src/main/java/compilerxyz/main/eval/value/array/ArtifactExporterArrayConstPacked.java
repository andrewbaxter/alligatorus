package compilerxyz.main.eval.value.array;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaDataPack;
import compilerxyz.main.gen.codec.ArtifactArrayValuePackedCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.Opt;

public record ArtifactExporterArrayConstPacked<T extends Type>(TypeArrayConst<T> type, JavaDataDescriptor descriptor)
        implements ArtifactExporter {

    @Override
    public EResult<Artifact> artifactExporterExport(ExprContext xx, QExprId loc, Object self) {
        return ArtifactSupport.implExportIndependentData(xx, self, () -> {
            return switch (Exporters.exportType(xx, loc, type.elementType)) {
                case EResult.Ok<Artifact> result -> {
                    var body = new ArtifactArrayValuePacked(result.value(), JavaDataPack.packArray(descriptor, self));
                    yield EResult.ok(ExporterRoot.ARRAY_CONST_PACKED.body(ArtifactArrayValuePackedCodec.toValue(body)));
                }
                case EResult.Failed<Artifact> result -> result.failedReerr();
            };
        });
    }

    @Override
    public EResult<Object> artifactExporterImportFromData(
            ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
        return ExporterRoot.ARRAY_CONST_PACKED.artifactExporterImportFromData(xx, loc, id, data);
    }
}
