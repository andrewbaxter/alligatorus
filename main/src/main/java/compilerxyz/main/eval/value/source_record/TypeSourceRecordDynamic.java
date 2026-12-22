package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ArtifactSupport.ArtifactIdHolder;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeMetadata;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectConsumeDynamicObject;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectFieldUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLiftLookup;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicObject;
import compilerxyz.main.eval.aspect.AspectSetDynamicDefault;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.AspectDynamicConstOf;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.composite.AspectDynamicCompositeDynamic;
import compilerxyz.main.eval.value.composite.AspectFieldCompositeDynamic;
import compilerxyz.main.eval.value.composite.CompositeField;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenAspectState;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactDataSourceRecordCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6563L)
public final class TypeSourceRecordDynamic implements Aspect, Type {

    public final Unique identity;

    public Unique state;
    public final String name;
    public Opt<TypeCompositeDynamic> composite = Opt.none();
    public final ArtifactIdHolder artifactIdCell = new ArtifactIdHolder();
    public Opt<DefinitionSet> set = Opt.none();
    private Opt<TypeMetadata> metadata = Opt.none();

    public TypeMetadata metadataOf() {
        if (metadata.optIsNone()) {
            var fields = new TList<TypeMetadata.Field>();
            if (composite.optIsSome()) {
                for (var entry : composite.optUnwrap().fields()) {
                    var fieldType = TypeCompositeDynamic.fieldType(entry.getValue());
                    fields.add(new TypeMetadata.Field(
                            entry.getKey(),
                            fieldType.typeDesc(),
                            Opt.some(new TypeMetadata.Nested.OfType(fieldType)),
                            Opt.none()));
                }
            }
            metadata = Opt.some(TypeMetadata.shared(new TypeMetadata.Content.TypeRecord(typeDesc(), fields)));
        }
        return metadata.optUnwrap();
    }

    public void mutated(Unique state) {
        this.state = state;
        metadata = Opt.none();
    }

    public void metadataImport(Artifact artifact) {
        metadata = Opt.some(TypeMetadata.imported(artifact));
    }

    public TypeSourceRecordDynamic(Unique identity, Unique state, String name) {
        this.identity = identity;
        this.state = state;
        this.name = name;
    }

    public static TypeCompositeDynamic compositeOfFields(TOrderedMap<ConstKey, Type> fields) {
        var out = new TOrderedMap<ConstKey, CompositeField>();
        for (var entry : fields.entrySet()) out.put(entry.getKey(), new CompositeField.Slot(entry.getValue()));
        return new TypeCompositeDynamic(IOrderedMap.from(out));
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
        return "record(" + name + ")";
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_RECORD_DYNAMIC);
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(identity) || key.equals(GenTrivialIdentityAspects.TYPE_SOURCE_RECORD_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindSourceRecordDynamic(this));
        }
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataSourceRecordDynamic(this));
        }
        if (key.equals(GenAspectState.AspectId)) {
            return Opt.some(new AspectStateSourceRecordDynamic(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicObject(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(AspectConsumeDynamicObject.INSTANCE);
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicDefault(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(AspectSetDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return composite.optMap(AspectDynamicCompositeDynamic::new);
        }
        if (key.equals(GenAspectField.AspectId)) {
            return composite.optMap(AspectFieldCompositeDynamic::new);
        }
        if (key.equals(GenAspectRecord.AspectId)) {
            if (composite.optIsNone()) return Opt.none();
            return composite.optUnwrap().typeAspect(xx, key);
        }
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstOf(new TypeSourceRecordConst(this)));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            if (composite.optIsNone()) return Opt.none();
            var fields = composite.optUnwrap();
            var liftable = AspectLiftLookup.nominalLiftable(
                    xx, identity, () -> GenAspectLift.getMaybe(xx, fields).optIsSome());
            if (!liftable) return Opt.none();
            return Opt.some(new AspectLiftSourceRecordDynamic(this, fields));
        }
        return Opt.none();
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, identity).optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        if (sourceType.typeAspect(xx, identity).optIsSome()) return true;
        return composite.optIsSome() && composite.optUnwrap().typeCanCastFrom(xx, loc, sourceType);
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optUnwrap().valueType().typeAspect(xx, identity).optIsSome()) {
            return EResult.ok(DynUtil.dynamicCastKeepingSource(xx, cv, this));
        }
        var fields = composite.optUnwrap();
        var erb = new Erb(loc);
        var convertedOpt = erb.mustEr(fields.typeCastFrom(xx, loc, cv));
        if (convertedOpt.optIsNone()) return erb.failed();
        var instanceOpt = erb.mustEr(fields.instantiate(xx, loc, convertedOpt.optUnwrap()));
        if (instanceOpt.optIsNone()) return erb.failed();
        return EResult.ok(DynUtil.dynamicCastKeepingSource(xx, instanceOpt.optUnwrap(), this));
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return destType.typeAspect(xx, identity).optIsSome();
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        return EResult.ok(DynUtil.dynamicCastKeepingSource(xx, cv, destType));
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var record = MustCast.mustCast(TypeSourceRecordDynamic.class, self);
            if (record.composite.optIsNone()) {
                return EResult.err(loc, "record '" + record.name + "' cannot be exported: its fields were never given");
            }
            return ArtifactSupport.implExportIndependentArtifact(xx, record.artifactIdCell, () -> {
                var erb = new Erb(loc);
                var defSetArt =
                        erb.mustEr(ExporterRoot.DEFINITION_SET.artifactExporterExport(xx, loc, record.set.optUnwrap()));
                if (defSetArt.optIsNone()) return erb.failed();
                var fields = new TOrderedMap<ConstKey, Artifact>();
                for (var entry : record.composite.optUnwrap().fields()) {
                    var art =
                            erb.mustEr(Exporters.exportType(xx, loc, TypeCompositeDynamic.fieldType(entry.getValue())));
                    if (art.optIsSome()) fields.put(entry.getKey(), art.optUnwrap());
                }
                var metadataArt = erb.mustEr(record.metadataOf().typeMetadataExport(xx, loc));
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var body = new ArtifactDataSourceRecord(
                        defSetArt.optUnwrap(),
                        record.identity,
                        record.state,
                        metadataArt.optUnwrap(),
                        record.name,
                        fields);
                return EResult.ok(makeBody.apply(ArtifactDataSourceRecordCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "TypeSourceRecordDynamic requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactDataSourceRecord body;
                        try {
                            body = ArtifactDataSourceRecordCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged("TypeSourceRecordDynamic data: failed to parse "
                                    + "ArtifactDataSourceRecord: " + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var record = new TypeSourceRecordDynamic(body.identity(), body.state(), body.name());
                        record.artifactIdCell.set(idValue);
                        var deps = new TList<Artifact>();
                        deps.add(body.defSet());
                        deps.addAll(body.fields().values());
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            record.set = Opt.some(MustCast.mustCast(
                                    DefinitionSet.class,
                                    switch (ArtifactSupport.independentFinalizeImportArtifact(
                                            xx2, loc2, body.defSet())) {
                                        case EResult.Ok<Object> result -> result.value();
                                        case EResult.Failed<Object> result ->
                                            throw new IllegalStateException(
                                                    "TypeSourceRecordDynamic::finalizer defSet artifact: "
                                                            + result.failedErrors());
                                    }));
                            var fields = new TOrderedMap<ConstKey, Type>();
                            for (var entry : body.fields().entrySet()) {
                                fields.put(
                                        entry.getKey(),
                                        switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                                xx2, loc2, entry.getValue())) {
                                            case EResult.Ok<Type> result -> result.value();
                                            case EResult.Failed<Type> result ->
                                                throw new IllegalStateException(
                                                        "TypeSourceRecordDynamic::finalizer field type: "
                                                                + result.failedErrors());
                                        });
                            }
                            record.composite = Opt.some(compositeOfFields(fields));
                            record.metadataImport(body.metadata());
                            return record;
                        };
                        return new Result.Ok<>(
                                new ArtifactSupport.ImportIndependentResult(Opt.some(record), deps, fin));
                    });
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
