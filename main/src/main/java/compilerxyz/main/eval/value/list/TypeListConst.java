package compilerxyz.main.eval.value.list;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.JavaDataPack;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectListConst;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenLists;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactListTypeCodec;
import compilerxyz.main.gen.codec.ArtifactListValuePackedCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.ListStore;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6152L)
public final class TypeListConst<T extends Type> implements Aspect, Type {

    public final T elementType;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public TypeListConst(T elementType) {
        this.elementType = elementType;
    }

    public Type elementType() {
        return elementType;
    }

    @Override
    public Type typeUnderlying(ExprContext xx) {
        return this;
    }

    @Override
    public Value typeValueOfUnderlying(ExprContext xx, Value underlying) {
        return underlying;
    }

    @Override
    public String typeDesc() {
        return "const list(" + elementType.typeDesc() + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicListConst<>(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_LIST_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectListConst.AspectId)) {
            return Opt.some(new AspectListConstListConst<>(this));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldListConst<>(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindListConst<>(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(ConstHost.artifactAspect(
                    xx,
                    TList.<Type>of(elementType),
                    descriptors -> new ArtifactExporterListConstPacked<>(this, descriptors.get(0)),
                    () -> new ArtifactExporterListConst<>(this)));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectPostDeserialize.AspectId)) {
            return Opt.some(PostDeserializeIdentity.INSTANCE);
        }
        return Opt.none();
    }

    static TList<Object> hostElements(Object host) {
        var store = MustCast.mustCast(ListStore.class, host);
        var out = new TList<Object>(store.listStoreSize());
        for (int i = 0; i < store.listStoreSize(); i++) out.add(store.listStoreBoxed(i));
        return out;
    }

    private static JsonValue listField(IOrderedMap<String, JsonValue> obj, String field, Json.FieldPath path) {
        return switch (obj.getOpt(field)) {
            case Opt.Some<JsonValue> opt -> opt.value();
            case Opt.None<JsonValue> opt ->
                throw new Json.DeserializationException("Missing required field '" + field + "'", path.field(field));
        };
    }

    public static ArtifactListValue artifactListValueParse(JsonValue data) {
        var path = Json.FieldPath.root();
        var obj = JsonValues.object(data, path);
        var exporterJson = listField(obj, "exporter", path);
        Opt<Artifact> exporter = switch (exporterJson) {
            case JsonValueNull ignored -> Opt.none();
            case JsonValueBoolean ignored -> Opt.some(ArtifactJson.decodeArtifact(exporterJson));
            case JsonValueNumber ignored -> Opt.some(ArtifactJson.decodeArtifact(exporterJson));
            case JsonValueString ignored -> Opt.some(ArtifactJson.decodeArtifact(exporterJson));
            case JsonValueArray ignored -> Opt.some(ArtifactJson.decodeArtifact(exporterJson));
            case JsonValueObject ignored -> Opt.some(ArtifactJson.decodeArtifact(exporterJson));
        };
        var refs = new TList<ArtifactIdSource>();
        for (var r : JsonValues.array(listField(obj, "refs", path), path.field("refs"))) {
            refs.add(ArtifactJson.decodeArtifactIdSource(r));
        }
        var refAt = new TList<Long>();
        var atPath = path.field("ref_at");
        for (var a : JsonValues.array(listField(obj, "ref_at", path), atPath)) {
            refAt.add(JsonValues.numberInt(a, atPath));
        }
        if (refs.size() != refAt.size()) {
            throw new Json.DeserializationException("refs and ref_at differ in length", path);
        }
        return new ArtifactListValue(
                ArtifactJson.decodeArtifact(listField(obj, "element_type", path)),
                exporter,
                TList.from(JsonValues.array(listField(obj, "datas", path), path.field("datas"))),
                refs,
                refAt);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "TypeListConst data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactListValue body;
            try {
                body = artifactListValueParse(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("TypeListConst data: failed to parse ArtifactListValue: " + e.getMessage());
            }
            return ArtifactSupport.implImportIndependentData(
                    xx,
                    loc,
                    id,
                    () -> switch (ArtifactSupport.importArtifact(xx, loc, body.elementType())) {
                        case EResult.Ok<Object> result ->
                            EResult.ok(GenLists.listDynamic(
                                            xx,
                                            TypeForms.dynamicForm(xx, MustCast.mustCast(Type.class, result.value())))
                                    .newStore());
                        case EResult.Failed<Object> result -> result.failedReerr();
                    },
                    (store, erb) -> {
                        Opt<ArtifactExporter> exporter = Opt.none();
                        if (body.exporter().optIsSome()) {
                            exporter = erb.mustEr(ArtifactSupport.importExporter(
                                    xx, loc, body.exporter().optUnwrap()));
                            if (exporter.optIsNone()) return;
                        }
                        var count = body.datas().size() + body.refs().size();
                        int di = 0;
                        int ri = 0;
                        for (long at = 0; at < count; at++) {
                            Opt<Object> element;
                            if (ri < body.refs().size() && body.refAt().get(ri) == at) {
                                element = erb.mustEr(ArtifactSupport.importArtifact(
                                        xx, loc, new Artifact.Ref(body.refs().get(ri))));
                                ri++;
                            } else {
                                if (exporter.optIsNone()) {
                                    throw new CacheDamaged("TypeListConst data: inline elements without an exporter");
                                }
                                element = erb.mustEr(exporter.optUnwrap()
                                        .artifactExporterImportFromData(
                                                xx,
                                                loc,
                                                Opt.none(),
                                                body.datas().get(di)));
                                di++;
                            }
                            if (element.optIsSome()) store.listStoreAddBoxed(element.optUnwrap());
                        }
                    });
        }
    };

    public static final ExporterRootDelegate DELEGATE_PACKED = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "TypeListConst packed data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            return ArtifactSupport.implImportIndependentData(
                    xx,
                    loc,
                    id,
                    () -> {
                        ArtifactListValuePacked body;
                        try {
                            body = ArtifactListValuePackedCodec.fromValue(data);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged(
                                    "TypeListConst data: failed to parse ArtifactListValuePacked: " + e.getMessage());
                        }
                        return switch (ArtifactSupport.importArtifact(xx, loc, body.elementType())) {
                            case EResult.Ok<Object> result -> {
                                var dynamic = GenLists.listDynamic(
                                        xx, TypeForms.dynamicForm(xx, MustCast.mustCast(Type.class, result.value())));
                                yield EResult.ok(dynamic.newStoreOfArray(JavaDataPack.unpackArray(
                                        JvmSort.descriptor(xx, dynamic.elementType), body.data())));
                            }
                            case EResult.Failed<Object> result -> result.failedReerr();
                        };
                    },
                    (store, erb) -> {});
        }
    };

    public static final ExporterRootDelegate TYPE_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var list = MustCast.mustCast(TypeListConst.class, self);
            var cell = list.artifactIdCell;
            return ArtifactSupport.implExportIndependentArtifact(xx, cell, () -> {
                Artifact elementArt;
                switch (Exporters.exportType(xx, loc, list.elementType())) {
                    case EResult.Ok<Artifact> result -> elementArt = result.value();
                    case EResult.Failed<Artifact> result -> {
                        return result.failedReerr();
                    }
                }
                var body = new ArtifactListType(elementArt);
                return EResult.ok(makeBody.apply(ArtifactListTypeCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "TypeListConst requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactListType body;
                        try {
                            body = ArtifactListTypeCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged(
                                    "TypeListConst data: failed to parse ArtifactListType: " + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var deps = new TList<Artifact>();
                        deps.add(body.elementType());
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var elementT = switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                    xx2, loc2, body.elementType())) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "TypeListConst::finalizer element type: " + result.failedErrors());
                            };
                            var out = new TypeListConst<>(elementT);
                            out.artifactIdCell.set(idValue);
                            return out;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.none(), deps, fin));
                    });
        }
    };

    EResult<CodeValue> dynamicCv(ExprContext xx, QExprId loc, CodeValue self) {
        return new ConvertListConst<>(this).convertToDynamic(xx, loc, self);
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var someOpt = other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_LIST_CONST_IDENTITY);
        if (someOpt.optIsNone()) return false;
        var o = MustCast.mustCast(TypeListConst.class, someOpt.optUnwrap());
        return elementType.typeIsEqual(xx, o.elementType);
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastFrom unreachable (typeCanCastFrom returned false)");
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        var dynamic = GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, elementType));
        return TypeListDynamic.canConvert(xx, loc, dynamic, destType);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        CodeValue dynamicCv;
        switch (dynamicCv(xx, loc, cv)) {
            case EResult.Ok<CodeValue> result -> dynamicCv = result.value();
            case EResult.Failed<CodeValue> result -> {
                return result.failedReerr();
            }
        }
        return Eval.typecheckConvert(xx, loc, destType, dynamicCv);
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.LIST_CONST_TYPE);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
