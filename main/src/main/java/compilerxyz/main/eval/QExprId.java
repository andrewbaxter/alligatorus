package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.gen.codec.ArtifactExprArtifactQExprIdCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import java.util.function.Function;

@BuiltinFull(uniqueId = 6018L, exporter = "QEXPR_ID")
@BuiltinPath("types.qexpr_id")
public record QExprId(SourceId source, Opt<Long> expr, Opt<QExprId> site) {
    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var id = MustCast.mustCast(QExprId.class, self);
            return EResult.ok(new Artifact.Inline(makeBody.apply(
                    ArtifactExprArtifactQExprIdCodec.toValue(ArtifactExpr.ArtifactQExprId.fromQExprId(id)))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactExpr.ArtifactQExprId body;
            try {
                body = ArtifactExprArtifactQExprIdCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("QExprId data: failed to parse ArtifactQExprId: " + e.getMessage());
            }
            return EResult.ok(body.toQExprId());
        }
    };

    public static QExprId root(SourceId source, Opt<Long> expr) {
        return new QExprId(source, expr, Opt.none());
    }

    public QExprId withSite(Opt<QExprId> site) {
        return new QExprId(source, expr, site);
    }
}
