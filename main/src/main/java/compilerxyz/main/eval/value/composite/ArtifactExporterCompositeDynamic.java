package compilerxyz.main.eval.value.composite;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.gen.codec.ArtifactCompositeDataCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;

public record ArtifactExporterCompositeDynamic(TypeCompositeDynamic type) implements ArtifactExporter {

    @Override
    public EResult<Artifact> artifactExporterExport(ExprContext xx, QExprId loc, Object self) {
        var sort = type.slotSort(xx);
        var klass = CompositeClassEmitter.getOrEmit(xx, sort.sortedTypes());
        if (!klass.isInstance(self)) {
            return EResult.err(
                    loc,
                    "export " + type.typeDesc() + ": expected " + klass.getName() + ", got "
                            + self.getClass().getName());
        }
        var erb = new Erb(loc);
        var typeArt = erb.mustErMaybeUnreachable(Exporters.exportType(xx, loc, type.description()));
        var slots = new TOrderedMap<ConstKey, Artifact>();
        for (var entry : type.fields()) {
            switch (entry.getValue()) {
                case CompositeField.Held held -> {}
                case CompositeField.Slot slot -> {
                    var slotArt = erb.mustErMaybeUnreachable(Exporters.exportData(
                            xx,
                            loc,
                            slot.type(),
                            CompositeClassEmitter.slotGet(
                                    klass,
                                    sort.slotOfKey().getOpt(entry.getKey()).optUnwrap(),
                                    self)));
                    if (slotArt.optIsSome()) slots.put(entry.getKey(), slotArt.optUnwrap());
                }
            }
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(new Artifact.Inline(ExporterRoot.COMPOSITE_DATA.body(
                ArtifactCompositeDataCodec.toValue(new ArtifactCompositeData(typeArt.optUnwrap(), slots)))));
    }

    @Override
    public EResult<Object> artifactExporterImportFromData(
            ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
        return ExporterRoot.COMPOSITE_DATA.artifactExporterImportFromData(xx, loc, id, data);
    }
}
