package compilerxyz.main.eval.value.map;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaDataPack;
import compilerxyz.main.gen.codec.ArtifactMapValuePackedCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Map;

public record ArtifactExporterMapConstPacked<K extends Type, V extends Type>(
        TypeMapConst<K, V> type, JavaDataDescriptor keyDescriptor, JavaDataDescriptor valueDescriptor)
        implements ArtifactExporter {

    @Override
    public EResult<Artifact> artifactExporterExport(ExprContext xx, QExprId loc, Object self) {
        return ArtifactSupport.implExportIndependentData(xx, self, () -> {
            var host = MustCast.mustCast(TOrderedMap.class, self);
            var erb = new Erb(loc);
            var keyTypeArt = erb.mustErMaybeUnreachable(Exporters.exportType(xx, loc, type.keyType));
            var valueTypeArt = erb.mustErMaybeUnreachable(Exporters.exportType(xx, loc, type.valueType));
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            var keys = new TList<Object>(host.size());
            var values = new TList<Object>(host.size());
            for (var raw : host.entrySet()) {
                var entry = MustCast.mustCast(Map.Entry.class, raw);
                keys.add(entry.getKey());
                values.add(entry.getValue());
            }
            var body = new ArtifactMapValuePacked(
                    keyTypeArt.optUnwrap(),
                    valueTypeArt.optUnwrap(),
                    JavaDataPack.pack(keyDescriptor, keys),
                    JavaDataPack.pack(valueDescriptor, values));
            return EResult.ok(ExporterRoot.MAP_CONST_PACKED.body(ArtifactMapValuePackedCodec.toValue(body)));
        });
    }

    @Override
    public EResult<Object> artifactExporterImportFromData(
            ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
        return ExporterRoot.MAP_CONST_PACKED.artifactExporterImportFromData(xx, loc, id, data);
    }
}
