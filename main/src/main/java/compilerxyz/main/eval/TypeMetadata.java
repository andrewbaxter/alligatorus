package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.codec.ArtifactTypeMetadataCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;
import java.util.function.Supplier;

public final class TypeMetadata {
    public sealed interface Nested {
        record OfType(Type type) implements Nested {}

        record Ready(TypeMetadata metadata) implements Nested {}
    }

    public record Field(ConstKey key, String display, Opt<Nested> nested, Opt<QExprId> definition) {}

    public sealed interface Content {
        record TypeObject(String display, TList<Field> fields, TList<Field> methods, TList<Unique> interfaces)
                implements Content {}

        record TypeRecord(String display, TList<Field> fields) implements Content {}

        record TypeUnion(String display, TList<Field> variants) implements Content {}

        record TypeInterface(String display, TList<Field> methods) implements Content {}

        record TypeFunction(String display, Opt<Type> param, Opt<Type> ret) implements Content {}
    }

    public sealed interface Share {
        record Cell(ArtifactSupport.ArtifactIdHolder cell) implements Share {}

        record Host(Object host) implements Share {}

        record Inline() implements Share {}
    }

    private final Share share;
    private final Opt<Content> content;

    public TypeMetadata(Share share, Opt<Content> content) {
        this.share = share;
        this.content = content;
    }

    public static TypeMetadata shared(Content content) {
        return new TypeMetadata(new Share.Cell(new ArtifactSupport.ArtifactIdHolder()), Opt.some(content));
    }

    public static TypeMetadata inline(Content content) {
        return new TypeMetadata(new Share.Inline(), Opt.some(content));
    }

    public static TypeMetadata imported(Artifact artifact) {
        ArtifactIdSource id = switch (artifact) {
            case Artifact.Ref artifactVariant -> artifactVariant.id();
            case Artifact.Inline artifactVariant ->
                throw new CacheDamaged("type metadata must be an artifact reference");
        };
        var cell = new ArtifactSupport.ArtifactIdHolder();
        cell.set(id);
        return new TypeMetadata(new Share.Cell(cell), Opt.none());
    }

    public static Field function(
            ConstKey key, String display, Opt<Type> param, Opt<Type> ret, Opt<QExprId> definition) {
        return new Field(
                key,
                display,
                Opt.some(new Nested.Ready(inline(new Content.TypeFunction(display, param, ret)))),
                definition);
    }

    public static EResult<Artifact> exportFunction(
            ExprContext xx, QExprId loc, String display, Opt<Type> param, Opt<Type> ret) {
        return inline(new Content.TypeFunction(display, param, ret)).typeMetadataExport(xx, loc);
    }

    public EResult<Artifact> typeMetadataExport(ExprContext xx, QExprId loc) {
        return ExporterRoot.TYPE_METADATA.artifactExporterExport(xx, loc, this);
    }

    private static EResult<ArtifactTypeMetadata.Typed> exportType(ExprContext xx, QExprId loc, Type type) {
        var display = type.typeDesc();
        var aspectOpt = GenAspectMetadata.getMaybe(xx, type);
        if (aspectOpt.optIsNone()) return EResult.ok(new ArtifactTypeMetadata.Typed(display, Opt.none(), Opt.none()));
        var aspect = aspectOpt.optUnwrap();
        var typeId = aspect.aspectMetadataTypeId();
        if (typeId.optIsSome()) {
            switch (typeId.optUnwrap()) {
                case Unique.Builtin unique -> {
                    return EResult.ok(new ArtifactTypeMetadata.Typed(display, typeId, Opt.none()));
                }
                case Unique.Source unique -> {}
            }
        }
        return switch (aspect.aspectMetadataArtifact(xx, loc)) {
            case EResult.Ok<Artifact> result ->
                EResult.ok(new ArtifactTypeMetadata.Typed(display, typeId, Opt.some(result.value())));
            case EResult.Failed<Artifact> result -> result.failedReerr();
        };
    }

    private static EResult<TList<ArtifactTypeMetadata.Field>> exportFields(
            ExprContext xx, QExprId loc, TList<Field> fields) {
        var erb = new Erb(loc);
        var out = new TList<ArtifactTypeMetadata.Field>(fields.size());
        for (var field : fields) {
            var typed = switch (field.nested) {
                case Opt.None<Nested> opt ->
                    Opt.some(new ArtifactTypeMetadata.Typed(field.display, Opt.none(), Opt.none()));
                case Opt.Some<Nested> opt ->
                    switch (opt.value()) {
                        case Nested.OfType nestedVariant -> erb.mustEr(exportType(xx, loc, nestedVariant.type()));
                        case Nested.Ready nestedVariant ->
                            erb.mustEr(nestedVariant.metadata().typeMetadataExport(xx, loc))
                                    .optMap(artifact -> new ArtifactTypeMetadata.Typed(
                                            field.display, Opt.none(), Opt.some(artifact)));
                    };
            };
            if (typed.optIsNone()) continue;
            out.add(new ArtifactTypeMetadata.Field(
                    field.key, typed.optUnwrap(), field.definition.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId)));
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return EResult.ok(out);
    }

    private static EResult<Opt<ArtifactTypeMetadata.Typed>> exportOptType(ExprContext xx, QExprId loc, Opt<Type> type) {
        if (type.optIsNone()) return EResult.ok(Opt.none());
        return switch (exportType(xx, loc, type.optUnwrap())) {
            case EResult.Ok<ArtifactTypeMetadata.Typed> result -> EResult.ok(Opt.some(result.value()));
            case EResult.Failed<ArtifactTypeMetadata.Typed> result -> result.failedReerr();
        };
    }

    private static EResult<ArtifactTypeMetadata> exportContent(ExprContext xx, QExprId loc, Content content) {
        var erb = new Erb(loc);
        Opt<ArtifactTypeMetadata> out = switch (content) {
            case Content.TypeObject contentVariant -> {
                var fields = erb.mustEr(exportFields(xx, loc, contentVariant.fields()));
                var methods = erb.mustEr(exportFields(xx, loc, contentVariant.methods()));
                if (fields.optIsNone() || methods.optIsNone()) yield Opt.none();
                yield Opt.some(new ArtifactTypeMetadata.TypeObject(
                        contentVariant.display(),
                        fields.optUnwrap(),
                        methods.optUnwrap(),
                        contentVariant.interfaces()));
            }
            case Content.TypeRecord contentVariant ->
                erb.mustEr(exportFields(xx, loc, contentVariant.fields()))
                        .optMap(fields -> new ArtifactTypeMetadata.TypeRecord(contentVariant.display(), fields));
            case Content.TypeUnion contentVariant ->
                erb.mustEr(exportFields(xx, loc, contentVariant.variants()))
                        .optMap(variants -> new ArtifactTypeMetadata.TypeUnion(contentVariant.display(), variants));
            case Content.TypeInterface contentVariant ->
                erb.mustEr(exportFields(xx, loc, contentVariant.methods()))
                        .optMap(methods -> new ArtifactTypeMetadata.TypeInterface(contentVariant.display(), methods));
            case Content.TypeFunction contentVariant -> {
                var param = erb.mustEr(exportOptType(xx, loc, contentVariant.param()));
                var ret = erb.mustEr(exportOptType(xx, loc, contentVariant.ret()));
                if (param.optIsNone() || ret.optIsNone()) yield Opt.none();
                yield Opt.some(new ArtifactTypeMetadata.TypeFunction(
                        contentVariant.display(), param.optUnwrap(), ret.optUnwrap()));
            }
        };
        if (out.optIsNone()) return erb.failed();
        return EResult.ok(out.optUnwrap());
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var metadata = MustCast.mustCast(TypeMetadata.class, self);
            Supplier<EResult<ArtifactBody>> produce = () -> {
                var content = switch (metadata.content) {
                    case Opt.Some<Content> opt -> opt.value();
                    case Opt.None<Content> opt ->
                        throw new IllegalStateException("imported type metadata exports through its reference");
                };
                return switch (exportContent(xx, loc, content)) {
                    case EResult.Ok<ArtifactTypeMetadata> result ->
                        EResult.ok(makeBody.apply(ArtifactTypeMetadataCodec.toValue(result.value())));
                    case EResult.Failed<ArtifactTypeMetadata> result -> result.failedReerr();
                };
            };
            return switch (metadata.share) {
                case Share.Cell shareVariant ->
                    ArtifactSupport.implExportIndependentArtifact(xx, shareVariant.cell(), produce);
                case Share.Host shareVariant ->
                    ArtifactSupport.implExportIndependentData(xx, shareVariant.host(), produce);
                case Share.Inline shareVariant ->
                    switch (produce.get()) {
                        case EResult.Ok<ArtifactBody> result -> EResult.ok(new Artifact.Inline(result.value()));
                        case EResult.Failed<ArtifactBody> result -> result.failedReerr();
                    };
            };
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
