package compilerxyz.main.eval.value.list;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBodyExporter;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record ArtifactExporterListConst<T extends Type>(TypeListConst<T> type) implements ArtifactExporter {

    @Override
    public EResult<Artifact> artifactExporterExport(ExprContext xx, QExprId loc, Object self) {
        return ArtifactSupport.implExportIndependentData(xx, self, () -> {
            var erb = new Erb(loc);
            var elementTypeArt = erb.mustEr(Exporters.exportType(xx, loc, type.elementType()));
            Opt<Artifact> exporter = Opt.none();
            var exporterText = "";
            var datas = new TList<JsonValue>();
            var refs = new TList<ArtifactIdSource>();
            var refAt = new TList<Long>();
            long at = 0;
            for (var host : TypeListConst.hostElements(self)) {
                var elementArt =
                        erb.mustEr(Exporters.exportData(xx, loc, TypeForms.registerForm(xx, type.elementType()), host));
                if (elementArt.optIsNone()) continue;
                switch (elementArt.optUnwrap()) {
                    case Artifact.Ref artifact -> {
                        refs.add(artifact.id());
                        refAt.add(at);
                    }
                    case Artifact.Inline artifact -> {
                        Artifact elementExporter =
                                switch (artifact.body().exporter()) {
                                    case ArtifactBodyExporter.Root artifactBodyExporter ->
                                        new Artifact.Inline(
                                                ExporterRoot.ROOT.body(new JsonValueString(ExporterRoot.ROOT.tag())));
                                    case ArtifactBodyExporter.Body artifactBodyExporter ->
                                        new Artifact.Inline(artifactBodyExporter.inner());
                                    case ArtifactBodyExporter.SourceRef artifactBodyExporter ->
                                        new Artifact.Ref(artifactBodyExporter.id());
                                };
                        var text = JsonValues.serialize(ArtifactJson.encodeArtifact(elementExporter));
                        if (exporter.optIsNone()) {
                            exporter = Opt.some(elementExporter);
                            exporterText = text;
                        } else if (!exporterText.equals(text)) {
                            throw new IllegalStateException(
                                    "ArtifactExporterListConst: elements of one list export through different"
                                            + " exporters: " + exporterText + " and " + text);
                        }
                        datas.add(artifact.body().data());
                    }
                }
                at++;
            }
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            var m = new TOrderedMap<String, JsonValue>();
            m.put("element_type", ArtifactJson.encodeArtifact(elementTypeArt.optUnwrap()));
            m.put(
                    "exporter",
                    switch (exporter) {
                        case Opt.Some<Artifact> opt -> ArtifactJson.encodeArtifact(opt.value());
                        case Opt.None<Artifact> opt -> new JsonValueNull();
                    });
            m.put("datas", new JsonValueArray(datas));
            var refsJson = new TList<JsonValue>(refs.size());
            for (var id : refs) refsJson.add(ArtifactJson.encodeArtifactIdSource(id));
            m.put("refs", new JsonValueArray(refsJson));
            var refAtJson = new TList<JsonValue>(refAt.size());
            for (var a : refAt) refAtJson.add(new JsonValueNumberInt(a));
            m.put("ref_at", new JsonValueArray(refAtJson));
            return EResult.ok(ExporterRoot.LIST_CONST.body(new JsonValueObject(m)));
        });
    }

    @Override
    public EResult<Object> artifactExporterImportFromData(
            ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
        return ExporterRoot.LIST_CONST.artifactExporterImportFromData(xx, loc, id, data);
    }
}
