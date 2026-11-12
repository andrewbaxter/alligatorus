package compilerxyz.main.eval.value.empty;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactValueEmptyCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import java.util.function.Function;

public record ValueEmpty(Type type) implements Value {
    public Type valueType() {
        return type;
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var value = MustCast.mustCast(ValueEmpty.class, self);
            return switch (Exporters.exportType(xx, loc, value.type)) {
                case EResult.Ok<Artifact> typeArt ->
                    EResult.ok(new Artifact.Inline(
                            makeBody.apply(ArtifactValueEmptyCodec.toValue(new ArtifactValueEmpty(typeArt.value())))));
                case EResult.Failed<Artifact> failed -> failed.failedReerr();
            };
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactValueEmpty body;
            try {
                body = ArtifactValueEmptyCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("ValueEmpty data: failed to parse ArtifactValueEmpty: " + e.getMessage());
            }
            return switch (ArtifactSupport.importArtifact(xx, loc, body.type())) {
                case EResult.Ok<Object> imported ->
                    EResult.ok(new ValueEmpty(MustCast.mustCast(Type.class, imported.value())));
                case EResult.Failed<Object> failed -> failed.failedReerr();
            };
        }
    };

    @Override
    public Opt<ArtifactExporter> valueArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.VALUE_EMPTY);
    }
}
