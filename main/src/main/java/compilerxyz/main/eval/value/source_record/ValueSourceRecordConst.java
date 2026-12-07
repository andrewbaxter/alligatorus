package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactSourceRecordConstValueCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;

public record ValueSourceRecordConst(TypeSourceRecordConst type, IOrderedMap<ConstKey, Value> fields) implements Value {

    @Override
    public Type valueType() {
        return type;
    }

    @Override
    public Opt<ArtifactExporter> valueArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_RECORD_VALUE_CONST);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var value = MustCast.mustCast(ValueSourceRecordConst.class, self);
            var erb = new Erb(loc);
            var typeArt = erb.mustEr(Exporters.exportType(xx, loc, value.type));
            var fieldArts = new TOrderedMap<ConstKey, Artifact>();
            for (var entry : value.fields) {
                var fieldArt = erb.mustEr(Exporters.exportValue(xx, loc, entry.getValue()));
                if (fieldArt.optIsSome()) fieldArts.put(entry.getKey(), fieldArt.optUnwrap());
            }
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            var body = new ArtifactSourceRecordConstValue(typeArt.optUnwrap(), fieldArts);
            return EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactSourceRecordConstValueCodec.toValue(body))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactSourceRecordConstValue body;
            try {
                body = ArtifactSourceRecordConstValueCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("ValueSourceRecordConst data: failed to parse ArtifactSourceRecordConstValue: "
                        + e.getMessage());
            }
            var erb = new Erb(loc);
            var typeOpt = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.type()));
            var fields = new TOrderedMap<ConstKey, Value>();
            for (var entry : body.fields().entrySet()) {
                var fieldOpt = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, entry.getValue()));
                if (fieldOpt.optIsSome()) {
                    fields.put(entry.getKey(), MustCast.mustCast(Value.class, fieldOpt.optUnwrap()));
                }
            }
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            return EResult.ok(new ValueSourceRecordConst(
                    MustCast.mustCast(TypeSourceRecordConst.class, typeOpt.optUnwrap()), IOrderedMap.from(fields)));
        }
    };

    @Override
    public Value valueUnderlying() {
        return this;
    }
}
