package compilerxyz.main.eval.value.map;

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
import compilerxyz.main.gen.codec.ArtifactMapTypeCodec;
import compilerxyz.main.gen.codec.ArtifactMapValueCodec;
import compilerxyz.main.gen.codec.ArtifactMapValuePackedCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6162L)
public final class TypeMapConst<K extends Type, V extends Type> implements Type, Aspect {

    public final K keyType;
    public final V valueType;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public TypeMapConst(K keyType, V valueType) {
        this.keyType = keyType;
        this.valueType = valueType;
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
        return "const map(" + keyType.typeDesc() + ", " + valueType.typeDesc() + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicMapConst<>(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_MAP_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldMapConst<>(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindMapConst<>(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(ConstHost.artifactAspect(
                    xx,
                    TList.<Type>of(keyType, valueType),
                    descriptors -> new ArtifactExporterMapConstPacked<>(this, descriptors.get(0), descriptors.get(1)),
                    () -> new ArtifactExporterMapConst<>(this)));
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
            return EResult.err(loc, "TypeMapConst data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactMapValue body;
            try {
                body = ArtifactMapValueCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("TypeMapConst data: failed to parse ArtifactMapValue: " + e.getMessage());
            }
            return ArtifactSupport.implImportIndependentData(
                    xx,
                    loc,
                    id,
                    () -> EResult.ok(ConstHost.hostMap(body.entries().size())),
                    (map, erb) -> {
                        for (var entryArt : body.entries()) {
                            var key = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, entryArt.key()));
                            var value = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, entryArt.value()));
                            if (key.optIsNone() || value.optIsNone()) continue;
                            map.put(key.optUnwrap(), value.optUnwrap());
                        }
                    });
        }
    };

    public static final ExporterRootDelegate DELEGATE_PACKED = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "TypeMapConst packed data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            return ArtifactSupport.implImportIndependentData(
                    xx,
                    loc,
                    id,
                    () -> {
                        ArtifactMapValuePacked body;
                        try {
                            body = ArtifactMapValuePackedCodec.fromValue(data);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged(
                                    "TypeMapConst data: failed to parse ArtifactMapValuePacked: " + e.getMessage());
                        }
                        var erb = new Erb(loc);
                        var keyTypeOpt = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.keyType()));
                        var valueTypeOpt = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.valueType()));
                        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                        var keyDynamic =
                                TypeForms.dynamicForm(xx, MustCast.mustCast(Type.class, keyTypeOpt.optUnwrap()));
                        var valueDynamic =
                                TypeForms.dynamicForm(xx, MustCast.mustCast(Type.class, valueTypeOpt.optUnwrap()));
                        var keys = JavaDataPack.unpack(JvmSort.descriptor(xx, keyDynamic), body.keys());
                        var values = JavaDataPack.unpack(JvmSort.descriptor(xx, valueDynamic), body.values());
                        if (keys.size() != values.size()) {
                            throw new CacheDamaged(
                                    "TypeMapConst packed data: " + keys.size() + " keys, " + values.size() + " values");
                        }
                        return EResult.ok(ConstHost.hostMap(keys, values));
                    },
                    (map, erb) -> {});
        }
    };

    public TypeMapDynamic<Type, Type> dynamicPair(ExprContext xx) {
        return new TypeMapDynamic<>(
                DynUtil.substituteBoxed(xx, TypeForms.dynamicForm(xx, keyType)),
                DynUtil.substituteBoxed(xx, TypeForms.dynamicForm(xx, valueType)));
    }

    public static final ExporterRootDelegate TYPE_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var map = MustCast.mustCast(TypeMapConst.class, self);
            var cell = map.artifactIdCell;
            return ArtifactSupport.implExportIndependentArtifact(xx, cell, () -> {
                var erb = new Erb(loc);
                var keyArt = erb.mustEr(Exporters.exportType(xx, loc, map.keyType));
                var valueArt = erb.mustEr(Exporters.exportType(xx, loc, map.valueType));
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var body = new ArtifactMapType(keyArt.optUnwrap(), valueArt.optUnwrap());
                return EResult.ok(makeBody.apply(ArtifactMapTypeCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "TypeMapConst requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactMapType body;
                        try {
                            body = ArtifactMapTypeCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged(
                                    "TypeMapConst data: failed to parse ArtifactMapType: " + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var deps = new TList<Artifact>();
                        deps.add(body.keyType());
                        deps.add(body.valueType());
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var keyT = switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                    xx2, loc2, body.keyType())) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "TypeMapConst::finalizer key type: " + result.failedErrors());
                            };
                            var valueT = switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                    xx2, loc2, body.valueType())) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "TypeMapConst::finalizer value type: " + result.failedErrors());
                            };
                            var out = new TypeMapConst<>(keyT, valueT);
                            out.artifactIdCell.set(idValue);
                            return out;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.none(), deps, fin));
                    });
        }
    };

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var someOpt = other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_MAP_CONST_IDENTITY);
        if (someOpt.optIsNone()) return false;
        var o = MustCast.mustCast(TypeMapConst.class, someOpt.optUnwrap());
        return keyType.typeIsEqual(xx, o.keyType) && valueType.typeIsEqual(xx, o.valueType);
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
        return dynamicPair(xx).typeIsEqual(xx, destType);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        return new ConvertMapConst<>(this).convertToDynamic(xx, loc, cv);
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.MAP_CONST_TYPE);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
