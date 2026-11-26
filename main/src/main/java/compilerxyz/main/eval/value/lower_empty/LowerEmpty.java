package compilerxyz.main.eval.value.lower_empty;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.codec.ArtifactLowerEmptyCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import java.util.function.Function;

@BuiltinFull(uniqueId = 6555L, exporter = "LOWER_EMPTY")
@BuiltinPath("types.lower_empty")
public record LowerEmpty(Type type) {

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var value = MustCast.mustCast(LowerEmpty.class, self);
            Artifact typeValue;
            switch (Exporters.exportType(xx, loc, value.type)) {
                case EResult.Ok<Artifact> result -> typeValue = result.value();
                case EResult.Failed<Artifact> result -> {
                    return result.failedReerr();
                }
            }
            var body = new ArtifactLowerEmpty(typeValue);
            return EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactLowerEmptyCodec.toValue(body))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactLowerEmpty body;
            try {
                body = ArtifactLowerEmptyCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("LowerEmpty data: failed to parse ArtifactLowerEmpty: " + e.getMessage());
            }
            return switch (ArtifactSupport.importArtifact(xx, loc, body.type())) {
                case EResult.Ok<Object> result ->
                    EResult.ok(new LowerEmpty(MustCast.mustCast(Type.class, result.value())));
                case EResult.Failed<Object> result -> result.failedReerr();
            };
        }
    };
}
