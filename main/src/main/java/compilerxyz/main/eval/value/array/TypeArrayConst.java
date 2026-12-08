package compilerxyz.main.eval.value.array;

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
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaDataPack;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactArrayTypeCodec;
import compilerxyz.main.gen.codec.ArtifactArrayValueCodec;
import compilerxyz.main.gen.codec.ArtifactArrayValuePackedCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.lang.reflect.Array;
import java.util.function.BiFunction;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6465L)
public final class TypeArrayConst<T extends Type> implements Aspect, Type {

    public final T elementType;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public TypeArrayConst(T elementType) {
        this.elementType = elementType;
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
        return "const array(" + elementType.typeDesc() + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicArrayConst<>(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_ARRAY_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldArrayConst<>(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindArrayConst<>(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(ConstHost.artifactAspect(
                    xx,
                    TList.<Type>of(elementType),
                    descriptors -> new ArtifactExporterArrayConstPacked<>(this, descriptors.get(0)),
                    () -> new ArtifactExporterArrayConst<>(this)));
        }
        if (key.equals(GenAspectPostDeserialize.AspectId)) {
            return Opt.some(PostDeserializeIdentity.INSTANCE);
        }
        return Opt.none();
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "TypeArrayConst data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactArrayValue body;
            try {
                body = ArtifactArrayValueCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("TypeArrayConst data: failed to parse ArtifactArrayValue: " + e.getMessage());
            }
            return ArtifactSupport.implImportIndependentData(
                    xx,
                    loc,
                    id,
                    () -> switch (ArtifactSupport.importArtifact(xx, loc, body.elementType())) {
                        case EResult.Ok<Object> result ->
                            EResult.ok(Array.newInstance(
                                    JvmSort.hostClass(
                                            JvmSort.descriptor(
                                                    xx,
                                                    TypeForms.dynamicForm(
                                                            xx, MustCast.mustCast(Type.class, result.value()))),
                                            DynUtil.classLoaderOrCreate(xx.vx.ix, new TList<>())),
                                    body.elements().size()));
                        case EResult.Failed<Object> result -> result.failedReerr();
                    },
                    (array, erb) -> {
                        for (int i = 0; i < body.elements().size(); i++) {
                            var element = erb.mustEr(ArtifactSupport.importArtifact(
                                    xx, loc, body.elements().get(i)));
                            if (element.optIsSome()) Array.set(array, i, element.optUnwrap());
                        }
                    });
        }
    };

    public static final ExporterRootDelegate DELEGATE_PACKED = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "TypeArrayConst packed data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            return ArtifactSupport.implImportIndependentData(
                    xx,
                    loc,
                    id,
                    () -> {
                        ArtifactArrayValuePacked body;
                        try {
                            body = ArtifactArrayValuePackedCodec.fromValue(data);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged(
                                    "TypeArrayConst data: failed to parse ArtifactArrayValuePacked: " + e.getMessage());
                        }
                        return switch (ArtifactSupport.importArtifact(xx, loc, body.elementType())) {
                            case EResult.Ok<Object> result -> {
                                var elementType = MustCast.mustCast(Type.class, result.value());
                                yield EResult.ok(JavaDataPack.unpackArray(
                                        JvmSort.descriptor(xx, TypeForms.dynamicForm(xx, elementType)), body.data()));
                            }
                            case EResult.Failed<Object> result -> result.failedReerr();
                        };
                    },
                    (array, erb) -> {});
        }
    };

    static EResult<Artifact> exportType(
            ExprContext xx,
            QExprId loc,
            ArtifactSupport.ArtifactIdHolder cell,
            Type elementType,
            Function<JsonValue, ArtifactBody> makeBody) {
        return ArtifactSupport.implExportIndependentArtifact(xx, cell, () -> {
            return switch (Exporters.exportType(xx, loc, elementType)) {
                case EResult.Ok<Artifact> result ->
                    EResult.ok(makeBody.apply(ArtifactArrayTypeCodec.toValue(new ArtifactArrayType(result.value()))));
                case EResult.Failed<Artifact> result -> result.failedReerr();
            };
        });
    }

    static EResult<Object> importType(
            ExprContext xx,
            QExprId loc,
            Opt<ArtifactIdSource> id,
            JsonValue data,
            BiFunction<Type, ArtifactIdSource, Type> make) {
        if (id.optIsNone()) {
            return EResult.err(loc, "array type requires an artifact id to deserialize");
        }
        var idValue = id.optUnwrap();
        return ArtifactSupport.implImportIndependentArtifact(
                xx,
                loc,
                idValue,
                data,
                (raw) -> {
                    ArtifactArrayType body;
                    try {
                        body = ArtifactArrayTypeCodec.fromValue(raw);
                    } catch (Json.DeserializationException e) {
                        throw new CacheDamaged("array type data: failed to parse ArtifactArrayType: " + e.getMessage());
                    }
                    return new Result.Ok<>(body);
                },
                (body) -> {
                    var deps = new TList<Artifact>();
                    deps.add(body.elementType());
                    ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> make.apply(
                            switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                    xx2, loc2, body.elementType())) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "array type::finalizer element type: " + result.failedErrors());
                            },
                            idValue);
                    return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.none(), deps, fin));
                });
    }

    public static final ExporterRootDelegate TYPE_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var array = MustCast.mustCast(TypeArrayConst.class, self);
            return exportType(xx, loc, array.artifactIdCell, array.elementType, makeBody);
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            return importType(xx, loc, id, data, (elementType, idValue) -> {
                var out = new TypeArrayConst<>(elementType);
                out.artifactIdCell.set(idValue);
                return out;
            });
        }
    };

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var someOpt = other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_ARRAY_CONST_IDENTITY);
        if (someOpt.optIsNone()) return false;
        var o = MustCast.mustCast(TypeArrayConst.class, someOpt.optUnwrap());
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
        return new TypeArrayDynamic<>(TypeForms.dynamicForm(xx, elementType)).typeIsEqual(xx, destType);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        return new ConvertArrayConst<>(this).convertToDynamic(xx, loc, cv);
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.ARRAY_CONST_TYPE);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
