package compilerxyz.main.eval.value.list;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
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
import compilerxyz.main.gen.codec.ArtifactListTypeCodec;
import compilerxyz.main.gen.codec.ArtifactListValueCodec;
import compilerxyz.main.gen.codec.ArtifactListValuePackedCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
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
            return Opt.some(new AspectArtifactListConst(
                    switch (ConstHost.packedDescriptor(xx, elementType)) {
                        case Opt.Some<JavaDataDescriptor> packed ->
                            new ArtifactExporterListConstPacked<>(this, packed.value());
                        case Opt.None<JavaDataDescriptor> n -> new ArtifactExporterListConst<>(this);
                    }));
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

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "TypeListConst data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            return ArtifactSupport.implImportIndependentData(xx, loc, id, () -> {
                ArtifactListValue body;
                try {
                    body = ArtifactListValueCodec.fromValue(data);
                } catch (Json.DeserializationException e) {
                    throw new CacheDamaged("TypeListConst data: failed to parse ArtifactListValue: " + e.getMessage());
                }
                var erb = new Erb(loc);
                var elementTypeOpt =
                        erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, body.elementType()));
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var elementType = MustCast.mustCast(Type.class, elementTypeOpt.optUnwrap());
                var hosts = new TList<Object>(body.elements().size());
                for (var elementArt : body.elements()) {
                    var element = erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, elementArt));
                    if (element.optIsSome()) hosts.add(element.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var store = GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, elementType))
                        .newStore();
                for (var element : hosts) store.listStoreAddBoxed(element);
                return EResult.ok(store);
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
            return ArtifactSupport.implImportIndependentData(xx, loc, id, () -> {
                ArtifactListValuePacked body;
                try {
                    body = ArtifactListValuePackedCodec.fromValue(data);
                } catch (Json.DeserializationException e) {
                    throw new CacheDamaged(
                            "TypeListConst data: failed to parse ArtifactListValuePacked: " + e.getMessage());
                }
                return switch (ArtifactSupport.importArtifact(xx, loc, body.elementType())) {
                    case EResult.Ok<Object> ok -> {
                        var dynamic = GenLists.listDynamic(
                                xx, TypeForms.dynamicForm(xx, MustCast.mustCast(Type.class, ok.value())));
                        var store = dynamic.newStore();
                        for (var element :
                                JavaDataPack.unpack(JvmSort.descriptor(xx, dynamic.elementType), body.data())) {
                            store.listStoreAddBoxed(element);
                        }
                        yield EResult.ok(store);
                    }
                    case EResult.Failed<Object> f -> f.failedReerr();
                };
            });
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
                    case EResult.Ok<Artifact> ok -> elementArt = ok.value();
                    case EResult.Failed<Artifact> f -> {
                        return f.failedReerr();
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
                            var elementT =
                                    switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                            xx2, loc2, body.elementType())) {
                                        case EResult.Ok<Type> ok -> ok.value();
                                        case EResult.Failed<Type> f ->
                                            throw new IllegalStateException(
                                                    "TypeListConst::finalizer element type: " + f.failedErrors());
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
        return GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, elementType)).typeIsEqual(xx, destType);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        return dynamicCv(xx, loc, cv);
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.LIST_CONST_TYPE);
    }
}
