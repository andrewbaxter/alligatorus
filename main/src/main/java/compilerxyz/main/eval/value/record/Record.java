package compilerxyz.main.eval.value.record;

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
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.composite.CompositeField;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.eval.value.constkey.TypeConstkeyDynamic;
import compilerxyz.main.gen.AspectType;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectConstKey;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseConst;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLower;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactRecordTypeCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6134L)
public record Record(IOrderedMap<ConstKey, RecordField> fields, ArtifactSupport.ArtifactIdHolder artifactIdCell)
        implements Aspect, Type, Value {

    public Record(IOrderedMap<ConstKey, RecordField> fields) {
        this(fields, new ArtifactSupport.ArtifactIdHolder());
    }

    public static Record positional(TList<RecordField> elements) {
        return new Record(IOrderedMap.from(ConstKey.indexed(elements)));
    }

    public static Record empty() {
        return new Record(IOrderedMap.ofEntries());
    }

    public EResult<CodeValue> accessOrDrop(ExprContext xx, QExprId loc, CodeValue selfCv, Opt<ConstKey> accessKey) {
        if (selfCv.value().optIsNone()) {
            throw new IllegalStateException("Record::accessOrDrop: CodeValue has no value");
        }
        var record = MustCast.mustCast(Record.class, selfCv.value().optUnwrap());
        var codes = new TList<Code>();
        codes.add(selfCv.code());
        EvalOutcome accessedOutcome = null;
        var held = new TList<CodeValue>();
        var fieldErrors = new TList<ExprErr>();
        for (var entry : record.fields()) {
            var k = entry.getKey();
            var f = entry.getValue();
            boolean isAccessed = accessKey.optIsSome() && accessKey.optUnwrap().equals(k);
            RecordField.EvalRes er;
            switch (f) {
                case RecordField.EvalRes recordField -> er = recordField;
                case RecordField.Dynamic recordField ->
                    throw new IllegalStateException("Record::accessOrDropSourceless: field '"
                            + k.constKeyToCanonical()
                            + "' is not EvalRes; sourceless value record cannot carry a"
                            + " RecordField.Dynamic entry");
            }
            CodeValue fieldCv;
            switch (er.result()) {
                case EResult.Ok<CodeValue> result -> fieldCv = result.value();
                case EResult.Failed<CodeValue> result -> {
                    fieldErrors.addAll(result.failedErrors());
                    continue;
                }
            }
            if (fieldCv.value().optIsNone()) {
                return EResult.err(
                        loc,
                        "Field '" + k.constKeyToCanonical()
                                + "' yields no value (a statement, a block falling through without a return, or"
                                + " one never falling through: throw/panic); this expression is not valid in a"
                                + " record field position");
            }
            Type fieldType = fieldCv.value().optUnwrap().valueType();
            if (isAccessed) {
                var useCv = fieldCv;
                var useConstOpt = GenAspectFieldUseConst.getMaybe(xx, fieldType);
                if (useConstOpt.optIsSome()) {
                    switch (useConstOpt.optUnwrap().aspectFieldUseConstFieldUseConst(xx, loc, fieldCv)) {
                        case EResult.Ok<CodeValue> result -> useCv = result.value();
                        case EResult.Failed<CodeValue> result -> {
                            return result.failedReerr();
                        }
                    }
                }
                codes.add(useCv.code());
                accessedOutcome = useCv.outcome();
                continue;
            }
            codes.add(fieldCv.code());
            held.add(new CodeValue(Code.none(loc), fieldCv.outcome()));
        }
        if (!fieldErrors.isEmpty()) return EResult.errs(fieldErrors);
        var dropErrors = new TList<ExprErr>();
        boolean dropEnded = false;
        for (int hi = held.size() - 1; hi >= 0 && !dropEnded; hi--) {
            switch (Eval.dropValue(xx, loc, held.get(hi))) {
                case EResult.Ok<Opt<CodeValue>> result -> {
                    if (result.value().optIsSome()) {
                        codes.add(result.value().optUnwrap().code());
                        dropEnded = result.value().optUnwrap().controlEnded();
                    }
                }
                case EResult.Failed<Opt<CodeValue>> result -> dropErrors.addAll(result.failedErrors());
            }
        }
        if (!dropErrors.isEmpty()) return EResult.errs(dropErrors);
        EvalOutcome outcome = EvalOutcome.NO_VALUE;
        if (dropEnded) {
            outcome = EvalOutcome.CONTROL_ENDED;
        } else if (accessKey.optIsSome()) {
            if (accessedOutcome == null) {
                return EResult.err(
                        loc, "Field '" + accessKey.optUnwrap().constKeyToCanonical() + "' not found on record value");
            }
            outcome = accessedOutcome;
        }
        var emitted = new TList<Code>();
        for (var code : codes) {
            if (!code.codeIsNone()) emitted.add(code);
        }
        if (emitted.isEmpty()) return EResult.ok(new CodeValue(Code.none(loc), outcome));
        return switch (xx.target.targetSeq(loc, emitted)) {
            case EResult.Ok<Code> result -> EResult.ok(new CodeValue(result.value(), outcome));
            case EResult.Failed<Code> result -> result.failedReerr();
        };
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
        var parts = new TList<String>(fields.size());
        for (var e : fields) {
            var tDesc = switch (e.getValue()) {
                case RecordField.Dynamic recordField -> recordField.type().typeDesc();
                case RecordField.EvalRes recordField -> {
                    var innerOpt = switch (recordField.result()) {
                        case EResult.Ok<CodeValue> result -> Opt.some(result.value());
                        case EResult.Mixed<CodeValue> result -> Opt.some(result.value());
                        case EResult.Errs<CodeValue> result -> Opt.<CodeValue>none();
                    };
                    if (innerOpt.optIsSome() && innerOpt.optUnwrap().value().optIsSome()) {
                        yield innerOpt.optUnwrap()
                                .value()
                                .optUnwrap()
                                .valueType()
                                .typeDesc();
                    }
                    yield "?";
                }
            };
            parts.add(e.getKey().constKeyToCanonical() + ": " + tDesc);
        }
        return "record(" + String.join(", ", parts) + ")";
    }

    public Type valueType() {
        for (var entry : fields) {
            switch (entry.getValue()) {
                case RecordField.EvalRes recordField -> {
                    switch (recordField.result()) {
                        case EResult.Ok<CodeValue> result -> {}
                        case EResult.Failed<CodeValue> result ->
                            throw new IllegalStateException("Record::valueType: field '"
                                    + entry.getKey().constKeyToCanonical() + "' holds errors: "
                                    + result.failedErrors());
                    }
                }
                case RecordField.Dynamic recordField -> {}
            }
        }
        return this;
    }

    public TypeCompositeDynamic dynamicForm(ExprContext xx) {
        var out = new TOrderedMap<ConstKey, CompositeField>();
        for (var entry : fields) {
            out.put(
                    entry.getKey(),
                    switch (entry.getValue()) {
                        case RecordField.Dynamic recordField ->
                            new CompositeField.Slot(TypeForms.registerForm(xx, recordField.type()));
                        case RecordField.EvalRes recordField -> new CompositeField.Held(recordField.result());
                    });
        }
        return new TypeCompositeDynamic(IOrderedMap.from(out));
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataRecord(this));
        }
        if (key.equals(GenTrivialIdentityAspects.RECORD_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectType.AspectId)) {
            var fieldAspects = new TOrderedMap<ConstKey, AspectType>();
            for (var entry : fields) {
                var fieldAspect = GenAspectType.getMaybe(xx, recordFieldType(entry.getValue()));
                if (fieldAspect.optIsNone()) return Opt.none();
                fieldAspects.put(entry.getKey(), fieldAspect.optUnwrap());
            }
            return Opt.some(new AspectTypeRecord(IOrderedMap.from(fieldAspects)));
        }
        if (key.equals(GenAspectLower.AspectId)) {
            return Opt.some(AspectLowerRecord.INSTANCE);
        }
        if (key.equals(GenAspectConstKey.AspectId)) {
            for (var field : fields()) {
                switch (field.getValue()) {
                    case RecordField.Dynamic recordField -> {
                        return Opt.none();
                    }
                    case RecordField.EvalRes recordField -> {
                        switch (recordField.result()) {
                            case EResult.Failed<CodeValue> result -> {
                                return Opt.none();
                            }
                            case EResult.Ok<CodeValue> result -> {
                                var cv = result.value();
                                if (cv.value().optIsNone()) return Opt.none();
                                if (GenAspectConstKey.getMaybe(
                                                xx, cv.value().optUnwrap().valueType())
                                        .optIsNone()) return Opt.none();
                            }
                        }
                    }
                }
            }
            return Opt.some(AspectConstKeyRecord.INSTANCE);
        }
        if (key.equals(GenAspectRecord.AspectId)) {
            return Opt.some(new AspectRecordRecord(this));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldRecord(this));
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(new AspectSetRecord(this));
        }
        if (key.equals(GenAspectDropDynamic.AspectId)) {
            return Opt.some(new AspectDropDynamicRecord(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindRecord(this));
        }
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicRecord(this));
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return GenAspectInitialBind.getMaybe(xx, dynamicForm(xx)).optMap(a -> a);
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
            var record = MustCast.mustCast(Record.class, self);
            var cell = record.artifactIdCell();
            return ArtifactSupport.implExportIndependentArtifact(xx, cell, () -> {
                var erb = new Erb(loc);
                var fieldArts = new TOrderedMap<ConstKey, ArtifactRecordField>();
                for (var entry : record.fields()) {
                    var key = entry.getKey();
                    switch (entry.getValue()) {
                        case RecordField.Dynamic recordField -> {
                            var artOpt = erb.mustEr(Exporters.exportType(xx, loc, recordField.type()));
                            if (artOpt.optIsSome())
                                fieldArts.put(key, new ArtifactRecordField(false, artOpt.optUnwrap()));
                        }
                        case RecordField.EvalRes recordField -> {
                            var cvOpt = erb.mustEr(recordField.result());
                            if (cvOpt.optIsNone()) continue;
                            var cv = cvOpt.optUnwrap();
                            if (cv.value().optIsNone()) {
                                erb.errPush("Record field has no value to serialize");
                                continue;
                            }
                            var artOpt = erb.mustEr(
                                    Exporters.exportValue(xx, loc, cv.value().optUnwrap()));
                            if (artOpt.optIsSome())
                                fieldArts.put(key, new ArtifactRecordField(true, artOpt.optUnwrap()));
                        }
                    }
                }
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var body = new ArtifactRecordType(fieldArts);
                return EResult.ok(makeBody.apply(ArtifactRecordTypeCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "Record requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactRecordType body;
                        try {
                            body = ArtifactRecordTypeCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged(
                                    "Record data: failed to parse ArtifactRecordType: " + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var deps = new TList<Artifact>();
                        for (var entry : body.fields().entrySet())
                            deps.add(entry.getValue().artifact());
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var fields = new TOrderedMap<ConstKey, RecordField>();
                            for (var entry : body.fields().entrySet()) {
                                if (entry.getValue().isValue()) {
                                    var ea = switch (ArtifactSupport.independentFinalizeImportArtifact(
                                            xx2, loc2, entry.getValue().artifact())) {
                                        case EResult.Ok<Object> result -> result.value();
                                        case EResult.Failed<Object> result ->
                                            throw new IllegalStateException(
                                                    "Record::finalizer field exporter: " + result.failedErrors());
                                    };
                                    var v = MustCast.mustCast(Value.class, ea);
                                    fields.put(
                                            entry.getKey(),
                                            new RecordField.EvalRes(EResult.ok(
                                                    new CodeValue(Code.none(loc2), EvalOutcome.ofValue(v)))));
                                } else {
                                    var t = switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                            xx2, loc2, entry.getValue().artifact())) {
                                        case EResult.Ok<Type> result -> result.value();
                                        case EResult.Failed<Type> result ->
                                            throw new IllegalStateException(
                                                    "Record::finalizer field type: " + result.failedErrors());
                                    };
                                    fields.put(entry.getKey(), new RecordField.Dynamic(t));
                                }
                            }
                            var out = new Record(IOrderedMap.from(fields));
                            out.artifactIdCell().set(idValue);
                            return out;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.none(), deps, fin));
                    });
        }
    };

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(xx, other, GenTrivialIdentityAspects.RECORD_IDENTITY, Record.class);
        if (oOpt.optIsNone()) return false;
        var o = oOpt.optUnwrap();
        if (fields.size() != o.fields().size()) return false;
        for (var entry : fields) {
            var otherFieldOpt = o.fields().getOpt(entry.getKey());
            if (otherFieldOpt.optIsNone()) return false;
            var otherField = otherFieldOpt.optUnwrap();
            var isSlot = switch (entry.getValue()) {
                case RecordField.Dynamic recordField -> true;
                case RecordField.EvalRes recordField -> false;
            };
            var otherIsSlot = switch (otherField) {
                case RecordField.Dynamic recordField -> true;
                case RecordField.EvalRes recordField -> false;
            };
            if (isSlot != otherIsSlot) return false;
            var thisType = recordFieldType(entry.getValue());
            var otherType = recordFieldType(otherField);
            if (!thisType.typeIsEqual(xx, otherType)) return false;
        }
        return true;
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        var srcAsp = GenAspectRecord.getMaybe(xx, sourceType);
        if (srcAsp.optIsNone()) {
            return false;
        }
        var srcTypes = srcAsp.optUnwrap().aspectRecordFieldTypes();
        if (srcTypes.size() != fields.size()) {
            return false;
        }
        for (var k : fields.keys()) {
            if (srcTypes.getOpt(k).optIsNone()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        var srcValue = cv.value().optUnwrap();
        var srcType = srcValue.valueType();
        if (AspectLookup.getMaybe(
                        xx,
                        srcType,
                        GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY,
                        TypeCompositeDynamic.class)
                .optIsSome()) {
            return dynamicForm(xx).typeCastFrom(xx, loc, cv);
        }
        var srcFields = GenAspectRecord.getMaybe(xx, srcType).optUnwrap().aspectRecordTakeFields(xx, loc, srcValue);
        var erb = new Erb(loc);
        var converted = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var destEntry : fields) {
            var key = destEntry.getKey();
            var srcFieldOpt = srcFields.getOpt(key);
            if (srcFieldOpt.optIsNone()) {
                erb.errPush("Record::typeCastFrom: source missing field '" + key.constKeyToCanonical() + "'");
                continue;
            }
            var srcField = erb.mustEr(srcFieldOpt.optUnwrap());
            if (srcField.optIsNone()) continue;
            var convOpt = erb.mustErCv(
                    Eval.typecheckConvert(xx, loc, recordFieldType(destEntry.getValue()), srcField.optUnwrap()));
            if (convOpt.optIsNone()) continue;
            converted.put(key, EResult.ok(convOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(xx.target.targetRecord(xx, loc, cv.code(), converted));
    }

    static Type recordFieldType(RecordField f) {
        return switch (f) {
            case RecordField.Dynamic recordField -> recordField.type();
            case RecordField.EvalRes recordField -> {
                var innerOpt = switch (recordField.result()) {
                    case EResult.Ok<CodeValue> result -> Opt.some(result.value());
                    case EResult.Mixed<CodeValue> result -> Opt.some(result.value());
                    case EResult.Errs<CodeValue> result -> Opt.<CodeValue>none();
                };
                if (innerOpt.optIsSome() && innerOpt.optUnwrap().value().optIsSome()) {
                    yield innerOpt.optUnwrap().value().optUnwrap().valueType();
                }
                throw new IllegalStateException("Record::recordFieldType: field has no value");
            }
        };
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_IDENTITY).optIsNone()) return false;
        for (var entry : fields) {
            if (!recordFieldType(entry.getValue()).typeCanCastTo(xx, loc, destType)) return false;
        }
        return true;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "Record::typeCastTo: CodeValue has no value");
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var fieldResults = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : MustCast.mustCast(Record.class, cv.value().optUnwrap()).fields()) {
            switch (entry.getValue()) {
                case RecordField.EvalRes recordField -> fieldResults.put(entry.getKey(), recordField.result());
                case RecordField.Dynamic recordField ->
                    throw new IllegalStateException("Record::typeCastTo: record value has a Dynamic field");
            }
        }
        var elems = new TList<JavaBytecodeReg>();
        var erb = new Erb(loc);
        for (var entry : fieldResults.entrySet()) {
            var key = entry.getKey();
            var elemOpt = erb.mustEr(entry.getValue());
            if (elemOpt.optIsNone()) continue;
            var elemCv = elemOpt.optUnwrap();
            if (elemCv.value().optIsNone()) {
                erb.errPush("Record::typeCastTo: field '" + key.constKeyToCanonical() + "' has no value");
                continue;
            }
            var fieldCast = erb.mustEr(elemCv.value().optUnwrap().valueType().typeCastTo(xx, loc, elemCv, destType));
            if (fieldCast.optIsNone()) continue;
            var fieldReg = erb.mustEr(DynUtil.materialize(xx, loc, fieldCast.optUnwrap()));
            var keyReg = erb.mustEr(TypeConstkeyDynamic.emitKey(xx, loc, b, key));
            if (fieldReg.optIsNone() || keyReg.optIsNone()) continue;
            elems.add(keyReg.optUnwrap());
            elems.add(b.reg(fieldReg.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var array = b.newObjectArray(elems);
        var out = b.invokeStatic(GenCodegenDescriptors.RECORD_NEW_DYNAMIC, array);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, destType));
    }

    @CodegenDescriptor
    public static Record newDynamic(Object[] pairs) {
        var fields = new TOrderedMap<ConstKey, RecordField>();
        for (int i = 0; i < pairs.length; i += 2) {
            var key = MustCast.mustCast(ConstKey.class, pairs[i]);
            var raw = pairs[i + 1];
            var t = MustCast.mustCast(Type.class, raw);
            fields.put(key, new RecordField.Dynamic(t));
        }
        return new Record(IOrderedMap.from(fields));
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.RECORD);
    }

    @Override
    public Opt<ArtifactExporter> valueArtifactExporter(ExprContext xx) {
        return typeArtifactExporter(xx);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        var selfTypes = new TOrderedMap<ConstKey, Type>();
        for (var entry : fields) selfTypes.put(entry.getKey(), recordFieldType(entry.getValue()));
        return typeMergeFieldWise(xx, loc, this, selfTypes, others);
    }

    public static EResult<Type> typeMergeFieldWise(
            ExprContext xx, QExprId loc, Type self, TOrderedMap<ConstKey, Type> selfTypes, TList<Type> others) {
        var otherFields = new TList<TOrderedMap<ConstKey, Type>>(others.size());
        for (var other : others) {
            var aspOpt = GenAspectRecord.getMaybe(xx, other);
            if (aspOpt.optIsNone()) return Type.typeMergeDefault(xx, loc, self, others);
            var types = aspOpt.optUnwrap().aspectRecordFieldTypes();
            if (types.size() != selfTypes.size()) return Type.typeMergeDefault(xx, loc, self, others);
            for (var k : selfTypes.keySet()) {
                if (types.getOpt(k).optIsNone()) return Type.typeMergeDefault(xx, loc, self, others);
            }
            otherFields.add(types);
        }
        var erb = new Erb(loc);
        var joined = new TOrderedMap<ConstKey, RecordField>();
        for (var entry : selfTypes.entrySet()) {
            var key = entry.getKey();
            var rest = new TList<Type>(otherFields.size());
            for (var types : otherFields)
                rest.add(fieldJoinForm(xx, types.getOpt(key).optUnwrap()));
            var mergedOpt = erb.mustEr(fieldJoinForm(xx, entry.getValue()).typeMerge(xx, loc, rest));
            if (mergedOpt.optIsNone()) continue;
            joined.put(key, new RecordField.Dynamic(mergedOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(new Record(IOrderedMap.from(joined)).dynamicForm(xx));
    }

    private static Type fieldJoinForm(ExprContext xx, Type fieldType) {
        if (AspectLookup.getMaybe(xx, fieldType, GenTrivialIdentityAspects.RECORD_IDENTITY, Record.class)
                .optIsSome()) {
            return fieldType;
        }
        return TypeForms.dynamicForm(xx, fieldType);
    }

    @Override
    public Value valueUnderlying() {
        return this;
    }
}
