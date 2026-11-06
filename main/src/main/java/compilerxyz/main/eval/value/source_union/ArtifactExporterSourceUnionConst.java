package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.codec.ArtifactSourceUnionValueCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record ArtifactExporterSourceUnionConst(TypeSourceUnionConst type) implements ArtifactExporter {

    @Override
    public EResult<Artifact> artifactExporterExport(ExprContext xx, QExprId loc, Object self) {
        var instance = MustCast.mustCast(SourceUnionInstance.class, self);
        int index = instance.sourceUnionInstanceVariantIndex();
        var payload = instance.sourceUnionInstancePayload();
        var erb = new Erb(loc);
        var unionArt = erb.mustErMaybeUnreachable(Exporters.exportType(xx, loc, type.union));
        var payloadArt = erb.mustErMaybeUnreachable(
                Exporters.exportData(xx, loc, TypeForms.constForm(xx, type.union.variants.get(index).type), payload));
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var body = new ArtifactSourceUnionValue(unionArt.optUnwrap(), index, payloadArt.optUnwrap());
        return EResult.ok(
                new Artifact.Inline(ExporterRoot.SOURCE_UNION_VALUE.body(ArtifactSourceUnionValueCodec.toValue(body))));
    }

    @Override
    public EResult<Object> artifactExporterImportFromData(
            ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
        return ExporterRoot.SOURCE_UNION_VALUE.artifactExporterImportFromData(xx, loc, id, data);
    }
}
