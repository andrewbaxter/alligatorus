package compilerxyz.main.eval.value.map;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectDynamicFixed;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicObject;
import compilerxyz.main.eval.aspect.AspectSetDynamicDefault;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.cursor.TypeCursorDynamic;
import compilerxyz.main.eval.value.cursor.TypeIterDynamic;
import compilerxyz.main.gen.AspectRecord;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactMapTypeCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Pair;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Map;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6122L)
public final class TypeMapDynamic<K extends Type, V extends Type> implements Aspect, Type {

    public final K keyType;
    public final V valueType;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public TypeMapDynamic(K keyType, V valueType) {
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
        return "map(" + keyType.typeDesc() + ", " + valueType.typeDesc() + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindMapDynamic<>(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_MAP_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectDropDynamic.AspectId)) {
            return GenAspectDropDynamic.getMaybe(xx, keyType).optIsSome()
                            || GenAspectDropDynamic.getMaybe(xx, valueType).optIsSome()
                    ? Opt.some(new AspectDropDynamicMapDynamic<>(this))
                    : Opt.none();
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldMapDynamic<>(this));
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicObject(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(new AspectConsumeDynamicMapDynamic<>(this));
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(
                    new AspectDynamicFixed(JavaDataDescriptor.fromClass(compilerxyz.prelude.util.TOrderedMap.class)));
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(AspectSetDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(new AspectBindDynamicMapDynamic<>(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindMapDynamic<>(this));
        }
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstMapDynamic<>(this));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicMapDynamic<>(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            var keyLift = GenAspectLift.getMaybe(xx, TypeForms.registerForm(xx, keyType));
            var valueLift = GenAspectLift.getMaybe(xx, TypeForms.registerForm(xx, valueType));
            if (keyLift.optIsNone() || valueLift.optIsNone()) return Opt.none();
            return Opt.some(new AspectLiftMapDynamic<>(this));
        }
        return Opt.none();
    }

    sealed interface FieldSpec {
        record GetFn(Type type) implements FieldSpec {}

        record HasFn(Type type) implements FieldSpec {}

        record PutFn(Type type) implements FieldSpec {}

        record IterFn(Type type) implements FieldSpec {}
    }

    TMap<ConstKey, FieldSpec> fieldSpecs() {
        return TMap.ofEntries(
                new Pair<>(new ConstKey.Str("get"), new FieldSpec.GetFn(new TypeMapGetFnDynamic(keyType, valueType))),
                new Pair<>(new ConstKey.Str("has"), new FieldSpec.HasFn(new TypeMapHasFnDynamic(keyType, valueType))),
                new Pair<>(new ConstKey.Str("put"), new FieldSpec.PutFn(new TypeMapPutFnDynamic(keyType, valueType))),
                new Pair<>(
                        new ConstKey.Str("iter"),
                        new FieldSpec.IterFn(
                                new TypeIterDynamic(new TypeCursorDynamic(new TypeCursorDynamic.Kind.OfMap(this))))));
    }

    public TypeMapEntryDynamic entryType() {
        return new TypeMapEntryDynamic(keyType, valueType);
    }

    public DynUtil.ElementDecode entryDecode() {
        return (b, raw) ->
                b.checkcast(JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Map.Entry.class)), raw);
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var mapOpt = AspectLookup.getMaybe(
                xx, other, GenTrivialIdentityAspects.TYPE_MAP_DYNAMIC_IDENTITY, TypeMapDynamic.class);
        return mapOpt.optIsSome()
                && keyType.typeIsEqual(xx, mapOpt.optUnwrap().keyType)
                && valueType.typeIsEqual(xx, mapOpt.optUnwrap().valueType);
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        if (typeIsEqual(xx, sourceType)) {
            return true;
        }
        return GenAspectRecord.getMaybe(xx, sourceType).optIsSome();
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeMapDynamic::typeCastFrom: CodeValue has no value");
        }
        var cvVal = cv.value().optUnwrap();
        var sourceType = cvVal.valueType();
        if (typeIsEqual(xx, sourceType)) {
            return EResult.ok(cv);
        }
        var aspectRecord = switch (GenAspectRecord.get(xx, loc, sourceType)) {
            case EResult.Ok<AspectRecord> result -> result.value();
            case EResult.Failed<AspectRecord> result ->
                throw new IllegalStateException("TypeMapDynamic::typeCastFrom record source: " + result.failedErrors());
        };
        var fieldCvs = aspectRecord.aspectRecordTakeFields(xx, loc, cvVal);
        var erb = new Erb(loc);
        var torderedMapIntname = JavaInternalName.fromClass(TOrderedMap.class);
        var descObject = JavaDataDescriptor.fromClass(Object.class);
        var putDesc = JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_VOID, TList.of(descObject, descObject));
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var map = b.newInstance(torderedMapIntname, JavaMethodDescriptor.fromConstructorParts(TList.of()));
        for (var entry : fieldCvs.entrySet()) {
            var fieldKey = entry.getKey();
            var inner = entry.getValue();
            var keyCv = new CodeValue(Code.none(loc), EvalOutcome.ofValue(Eval.constKeyValue(loc, fieldKey)));
            var keyOpt = erb.mustEr(DynUtil.materialize(xx, loc, keyType, keyCv));
            var entryOpt = erb.mustEr(inner);
            if (entryOpt.optIsNone()) continue;
            var valOpt = erb.mustEr(DynUtil.materialize(xx, loc, valueType, entryOpt.optUnwrap()));
            if (keyOpt.optIsNone() || valOpt.optIsNone()) continue;
            var k = b.reg(keyOpt.optUnwrap());
            var v = b.reg(valOpt.optUnwrap());
            b.invokeVirtualVoid(torderedMapIntname, "put", putDesc, map, k, v);
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(DynUtil.regToValue(xx, b.code(), map, this));
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastTo unreachable (typeCanCastTo returned false)");
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.MAP_DYNAMIC);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var map = MustCast.mustCast(TypeMapDynamic.class, self);
            return ArtifactSupport.implExportIndependentArtifact(xx, map.artifactIdCell, () -> {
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
                return EResult.err(loc, "TypeMapDynamic requires an artifact id to deserialize");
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
                                    "TypeMapDynamic data: failed to parse ArtifactMapType: " + e.getMessage());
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
                                            "TypeMapDynamic::finalizer key type: " + result.failedErrors());
                            };
                            var valueT = switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                    xx2, loc2, body.valueType())) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "TypeMapDynamic::finalizer value type: " + result.failedErrors());
                            };
                            var out = new TypeMapDynamic(keyT, valueT);
                            out.artifactIdCell.set(idValue);
                            return out;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.none(), deps, fin));
                    });
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
