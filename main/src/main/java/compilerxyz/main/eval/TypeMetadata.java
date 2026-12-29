package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenBuiltinPaths;
import compilerxyz.main.gen.codec.ArtifactTypeMetadataFieldCodec;
import compilerxyz.main.gen.codec.ArtifactTypeMetadataTypedCodec;
import compilerxyz.main.gen.codec.UniqueCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;
import java.util.function.Supplier;

public final class TypeMetadata {
    public sealed interface Nested {
        record OfType(Type type) implements Nested {}

        record Ready(TypeMetadata metadata) implements Nested {}
    }

    public record Field(ConstKey key, String display, Opt<Nested> nested, Opt<QExprId> definition) {}

    public sealed interface Content {
        record TypeObject(
                String display, Opt<String> name, TList<Field> fields, TList<Field> methods, TList<Unique> interfaces)
                implements Content {}

        record TypeRecord(String display, TList<Field> fields) implements Content {}

        record TypeUnion(String display, TList<Field> variants) implements Content {}

        record TypeInterface(String display, TList<Field> methods) implements Content {}

        record TypeFunction(String display, Opt<Type> param, Opt<Type> ret) implements Content {}

        record TypeOfType(String display, Type denoted) implements Content {}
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

    public static ArtifactIdSource importedId(Artifact artifact) {
        return switch (artifact) {
            case Artifact.Ref artifactVariant -> artifactVariant.id();
            case Artifact.Inline artifactVariant ->
                throw new CacheDamaged("type metadata must be an artifact reference");
        };
    }

    public static TypeMetadata imported(Artifact artifact) {
        var cell = new ArtifactSupport.ArtifactIdHolder();
        cell.set(importedId(artifact));
        return new TypeMetadata(new Share.Cell(cell), Opt.none());
    }

    public static Field function(
            ConstKey key,
            ArtifactSupport.ArtifactIdHolder cell,
            String display,
            Opt<Type> param,
            Opt<Type> ret,
            Opt<QExprId> definition) {
        return new Field(
                key,
                display,
                Opt.some(new Nested.Ready(new TypeMetadata(
                        new Share.Cell(cell), Opt.some(new Content.TypeFunction(display, param, ret))))),
                definition);
    }

    public static EResult<Artifact> exportFunction(
            ExprContext xx, QExprId loc, Share share, String display, Opt<Type> param, Opt<Type> ret) {
        return new TypeMetadata(share, Opt.some(new Content.TypeFunction(display, param, ret)))
                .typeMetadataExport(xx, loc);
    }

    public EResult<Artifact> typeMetadataExport(ExprContext xx, QExprId loc) {
        return ExporterRoot.TYPE_METADATA.artifactExporterExport(xx, loc, this);
    }

    private static EResult<ArtifactTypeMetadataTyped> exportType(ExprContext xx, QExprId loc, Type type) {
        var display = type.typeDesc();
        var path = GenBuiltinPaths.pathOf(xx, TypeForms.registerForm(xx, type));
        var aspectOpt = GenAspectMetadata.getMaybe(xx, type);
        if (aspectOpt.optIsNone())
            return EResult.ok(new ArtifactTypeMetadataTyped(display, Opt.none(), Opt.none(), path));
        var aspect = aspectOpt.optUnwrap();
        var typeId = aspect.aspectMetadataIdentity();
        if (typeId.optIsSome()) {
            switch (typeId.optUnwrap()) {
                case Unique.Builtin unique -> {
                    return EResult.ok(new ArtifactTypeMetadataTyped(display, typeId, Opt.none(), path));
                }
                case Unique.Source unique -> {}
            }
        }
        return switch (aspect.aspectMetadataArtifact(xx, loc)) {
            case EResult.Ok<Artifact> result ->
                EResult.ok(new ArtifactTypeMetadataTyped(display, typeId, Opt.some(result.value()), path));
            case EResult.Failed<Artifact> result -> result.failedReerr();
        };
    }

    private static EResult<TList<ArtifactTypeMetadataField>> exportFields(
            ExprContext xx, QExprId loc, TList<Field> fields) {
        var erb = new Erb(loc);
        var out = new TList<ArtifactTypeMetadataField>(fields.size());
        for (var field : fields) {
            var typed = switch (field.nested) {
                case Opt.None<Nested> opt ->
                    Opt.some(new ArtifactTypeMetadataTyped(field.display, Opt.none(), Opt.none(), Opt.none()));
                case Opt.Some<Nested> opt ->
                    switch (opt.value()) {
                        case Nested.OfType nestedVariant -> erb.mustEr(exportType(xx, loc, nestedVariant.type()));
                        case Nested.Ready nestedVariant ->
                            erb.mustEr(nestedVariant.metadata().typeMetadataExport(xx, loc))
                                    .optMap(artifact -> new ArtifactTypeMetadataTyped(
                                            field.display, Opt.none(), Opt.some(artifact), Opt.none()));
                    };
            };
            if (typed.optIsNone()) continue;
            out.add(new ArtifactTypeMetadataField(
                    field.key, typed.optUnwrap(), field.definition.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId)));
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        return EResult.ok(out);
    }

    private static EResult<Opt<ArtifactTypeMetadataTyped>> exportOptType(ExprContext xx, QExprId loc, Opt<Type> type) {
        if (type.optIsNone()) return EResult.ok(Opt.none());
        return switch (exportType(xx, loc, type.optUnwrap())) {
            case EResult.Ok<ArtifactTypeMetadataTyped> result -> EResult.ok(Opt.some(result.value()));
            case EResult.Failed<ArtifactTypeMetadataTyped> result -> result.failedReerr();
        };
    }

    public static final String KEY_PREFIX = "alligatorus/";
    public static final String KEY_DISPLAY = KEY_PREFIX + "display";
    public static final String KEY_NAME = KEY_PREFIX + "name";
    public static final String KEY_FIELDS = KEY_PREFIX + "fields";
    public static final String KEY_METHODS = KEY_PREFIX + "methods";
    public static final String KEY_VARIANTS = KEY_PREFIX + "variants";
    public static final String KEY_INTERFACES = KEY_PREFIX + "interfaces";
    public static final String KEY_PARAM = KEY_PREFIX + "param";
    public static final String KEY_RET = KEY_PREFIX + "ret";
    public static final String KEY_DENOTES = KEY_PREFIX + "denotes";

    private static JsonValue fieldsJson(TList<ArtifactTypeMetadataField> fields) {
        var out = new TList<JsonValue>(fields.size());
        for (var field : fields) out.add(ArtifactTypeMetadataFieldCodec.toValue(field));
        return new JsonValueArray(out);
    }

    private static EResult<JsonValue> exportContent(ExprContext xx, QExprId loc, Content content) {
        var erb = new Erb(loc);
        var out = new TOrderedMap<String, JsonValue>();
        switch (content) {
            case Content.TypeObject contentVariant -> {
                out.put(KEY_DISPLAY, new JsonValueString(contentVariant.display()));
                if (contentVariant.name().optIsSome()) {
                    out.put(KEY_NAME, new JsonValueString(contentVariant.name().optUnwrap()));
                }
                var fields = erb.mustEr(exportFields(xx, loc, contentVariant.fields()));
                var methods = erb.mustEr(exportFields(xx, loc, contentVariant.methods()));
                if (fields.optIsNone() || methods.optIsNone()) return erb.failed();
                out.put(KEY_FIELDS, fieldsJson(fields.optUnwrap()));
                out.put(KEY_METHODS, fieldsJson(methods.optUnwrap()));
                var interfaces =
                        new TList<JsonValue>(contentVariant.interfaces().size());
                for (var identity : contentVariant.interfaces()) interfaces.add(UniqueCodec.toValue(identity));
                out.put(KEY_INTERFACES, new JsonValueArray(interfaces));
            }
            case Content.TypeRecord contentVariant -> {
                out.put(KEY_DISPLAY, new JsonValueString(contentVariant.display()));
                var fields = erb.mustEr(exportFields(xx, loc, contentVariant.fields()));
                if (fields.optIsNone()) return erb.failed();
                out.put(KEY_FIELDS, fieldsJson(fields.optUnwrap()));
            }
            case Content.TypeUnion contentVariant -> {
                out.put(KEY_DISPLAY, new JsonValueString(contentVariant.display()));
                var variants = erb.mustEr(exportFields(xx, loc, contentVariant.variants()));
                if (variants.optIsNone()) return erb.failed();
                out.put(KEY_VARIANTS, fieldsJson(variants.optUnwrap()));
            }
            case Content.TypeInterface contentVariant -> {
                out.put(KEY_DISPLAY, new JsonValueString(contentVariant.display()));
                var methods = erb.mustEr(exportFields(xx, loc, contentVariant.methods()));
                if (methods.optIsNone()) return erb.failed();
                out.put(KEY_METHODS, fieldsJson(methods.optUnwrap()));
            }
            case Content.TypeFunction contentVariant -> {
                out.put(KEY_DISPLAY, new JsonValueString(contentVariant.display()));
                var param = erb.mustEr(exportOptType(xx, loc, contentVariant.param()));
                var ret = erb.mustEr(exportOptType(xx, loc, contentVariant.ret()));
                if (param.optIsNone() || ret.optIsNone()) return erb.failed();
                if (param.optUnwrap().optIsSome()) {
                    out.put(
                            KEY_PARAM,
                            ArtifactTypeMetadataTypedCodec.toValue(
                                    param.optUnwrap().optUnwrap()));
                }
                if (ret.optUnwrap().optIsSome()) {
                    out.put(
                            KEY_RET,
                            ArtifactTypeMetadataTypedCodec.toValue(
                                    ret.optUnwrap().optUnwrap()));
                }
            }
            case Content.TypeOfType contentVariant -> {
                out.put(KEY_DISPLAY, new JsonValueString(contentVariant.display()));
                var denoted = erb.mustEr(exportType(xx, loc, contentVariant.denoted()));
                if (denoted.optIsNone()) return erb.failed();
                out.put(KEY_DENOTES, ArtifactTypeMetadataTypedCodec.toValue(denoted.optUnwrap()));
            }
        }
        return EResult.ok(new JsonValueObject(out));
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
                    case EResult.Ok<JsonValue> result -> EResult.ok(makeBody.apply(result.value()));
                    case EResult.Failed<JsonValue> result -> result.failedReerr();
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
            return switch (data) {
                case JsonValueObject json -> EResult.ok(json);
                case JsonValueArray json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueString json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueNumber json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueBoolean json -> throw new CacheDamaged("type metadata must be a JSON object");
                case JsonValueNull json -> throw new CacheDamaged("type metadata must be a JSON object");
            };
        }
    };
}
