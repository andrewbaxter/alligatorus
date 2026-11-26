package compilerxyz.main.eval.value.list;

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
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.GenLists;
import compilerxyz.main.gen.codec.ArtifactListValuePackedCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.ListStore;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record ArtifactExporterListConstPacked<T extends Type>(TypeListConst<T> type, JavaDataDescriptor descriptor)
        implements ArtifactExporter {

    @Override
    public EResult<Artifact> artifactExporterExport(ExprContext xx, QExprId loc, Object self) {
        return ArtifactSupport.implExportIndependentData(xx, self, () -> {
            return switch (Exporters.exportType(xx, loc, type.elementType())) {
                case EResult.Ok<Artifact> result -> {
                    var dynamic = GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, type.elementType()));
                    var body = new ArtifactListValuePacked(
                            result.value(),
                            JavaDataPack.packArray(
                                    descriptor, dynamic.storeToArray(MustCast.mustCast(ListStore.class, self))));
                    yield EResult.ok(ExporterRoot.LIST_CONST_PACKED.body(ArtifactListValuePackedCodec.toValue(body)));
                }
                case EResult.Failed<Artifact> result -> result.failedReerr();
            };
        });
    }

    @Override
    public EResult<Object> artifactExporterImportFromData(
            ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
        return ExporterRoot.LIST_CONST_PACKED.artifactExporterImportFromData(xx, loc, id, data);
    }
}
