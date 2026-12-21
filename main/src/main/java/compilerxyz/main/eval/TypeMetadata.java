package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.gen.GenAspectEnumerate;
import compilerxyz.main.gen.codec.ArtifactTypeMetadataCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

public final class TypeMetadata {
    public record Field(ConstKey key, String display, Opt<Type> type, Opt<QExprId> definition) {}

    private record Content(String display, TList<Field> fields) {}

    private final ArtifactSupport.ArtifactIdHolder cell = new ArtifactSupport.ArtifactIdHolder();
    private final Opt<Content> content;

    private TypeMetadata(Opt<Content> content) {
        this.content = content;
    }

    public static TypeMetadata of(String display, TList<Field> fields) {
        return new TypeMetadata(Opt.some(new Content(display, fields)));
    }

    public static TypeMetadata imported(Artifact artifact) {
        ArtifactIdSource id = switch (artifact) {
            case Artifact.Ref artifactVariant -> artifactVariant.id();
            case Artifact.Inline artifactVariant ->
                throw new CacheDamaged("type metadata must be an artifact reference");
        };
        var out = new TypeMetadata(Opt.none());
        out.cell.set(id);
        return out;
    }

    public EResult<Artifact> typeMetadataExport(ExprContext xx, QExprId loc) {
        return ExporterRoot.TYPE_METADATA.artifactExporterExport(xx, loc, this);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var metadata = MustCast.mustCast(TypeMetadata.class, self);
            return ArtifactSupport.implExportIndependentArtifact(xx, metadata.cell, () -> {
                var content = switch (metadata.content) {
                    case Opt.Some<Content> opt -> opt.value();
                    case Opt.None<Content> opt ->
                        throw new IllegalStateException("imported type metadata exports through its reference");
                };
                var erb = new Erb(loc);
                var fields = new TList<ArtifactTypeMetadata.Field>(content.fields.size());
                for (var field : content.fields) {
                    Opt<Artifact> fieldMetadata = Opt.none();
                    if (field.type.optIsSome()) {
                        var enumerate = GenAspectEnumerate.getMaybe(xx, field.type.optUnwrap());
                        if (enumerate.optIsSome()) {
                            fieldMetadata = erb.mustEr(enumerate.optUnwrap().aspectEnumerateMetadata(xx, loc));
                            if (fieldMetadata.optIsNone()) continue;
                        }
                    }
                    fields.add(new ArtifactTypeMetadata.Field(
                            field.key,
                            field.display,
                            fieldMetadata,
                            field.definition.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId)));
                }
                if (!erb.errors().isEmpty()) return erb.failed();
                var body = new ArtifactTypeMetadata(content.display, fields);
                return EResult.ok(makeBody.apply(ArtifactTypeMetadataCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            try {
                return EResult.ok(ArtifactTypeMetadataCodec.fromValue(data));
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("type metadata: failed to parse ArtifactTypeMetadata: " + e.getMessage());
            }
        }
    };
}
