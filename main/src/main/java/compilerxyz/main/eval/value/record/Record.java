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
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.AspectConstDynamicOf;
import compilerxyz.main.eval.value.composite.CompositeField;
import compilerxyz.main.eval.value.composite.CompositeKind;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.eval.value.hosted.TypeHostedConst;
import compilerxyz.main.eval.value.object.ObjectLiftKind;
import compilerxyz.main.eval.value.object.TypeObjectConst;
import compilerxyz.main.eval.value.object.TypeObjectDynamic;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.tuple.Tuple;
import compilerxyz.main.gen.AspectType;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseConst;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactRecordDataCodec;
import compilerxyz.main.gen.codec.ArtifactRecordTypeCodec;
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

    public EResult<CodeValue> accessOrDrop(ExprContext xx, QExprId loc, CodeValue selfCv, Opt<ConstKey> accessKey) {
        if (selfCv.value().optIsNone()) {
            throw new IllegalStateException("Record::accessOrDrop: CodeValue has no value");
        }
        return switch (selfCv.value().optUnwrap()) {
            case Record record -> {
                var b = new JavaBytecodeBuilder(loc);
                var carryRes = b.addCode(loc, selfCv.code());
                if (carryRes.optIsSome()) yield EResult.errs(carryRes.optUnwrap());
                EvalOutcome accessedOutcome = null;
                var held = new TList<CodeValue>();
                for (var entry : record.fields()) {
                    var k = entry.getKey();
                    var f = entry.getValue();
                    boolean isAccessed =
                            accessKey.optIsSome() && accessKey.optUnwrap().equals(k);
                    RecordField.EvalRes er;
                    switch (f) {
                        case RecordField.EvalRes erVal -> er = erVal;
                        case RecordField.Dynamic d ->
                            throw new IllegalStateException("Record::accessOrDropSourceless: field '"
                                    + k.constKeyToCanonical()
                                    + "' is not EvalRes; sourceless value record cannot carry a"
                                    + " RecordField.Dynamic entry");
                    }
                    var res = er.result();
                    if (res.hasErrors()) {
                        if (isAccessed) {
                            yield EResult.err(loc, "Field '" + k.constKeyToCanonical() + "' evaluated to error");
                        }
                        continue;
                    }
                    var cv = res.valueOpt();
                    if (!res.hasErrors()
                            && cv.optIsSome()
                            && cv.optUnwrap().value().optIsNone()) {
                        yield EResult.err(
                                loc,
                                "Field '" + k.constKeyToCanonical()
                                        + "' yields no value (a statement, a block falling through without a return, or"
                                        + " one never falling through: throw/panic); this expression is not valid in a"
                                        + " record field position");
                    }
                    var fieldCv = res.requireValue("Record::accessOrDropSourceless field");
                    Type fieldType = fieldCv.value().optUnwrap().valueType();
                    if (isAccessed) {
                        var useCv = fieldCv;
                        var useConstOpt = GenAspectFieldUseConst.getMaybe(xx, fieldType);
                        if (useConstOpt.optIsSome()) {
                            var useRes = useConstOpt.optUnwrap().aspectFieldUseConstFieldUseConst(xx, loc, fieldCv);
                            if (useRes.hasErrors()) yield useRes.reerr();
                            useCv = useRes.requireValue("Record::accessOrDropSourceless useConst");
                        }
                        var useAdd = b.addCode(loc, useCv.code());
                        if (useAdd.optIsSome()) yield EResult.errs(useAdd.optUnwrap());
                        accessedOutcome = useCv.outcome();
                        continue;
                    }
                    var fieldAdd = b.addCode(loc, fieldCv.code());
                    if (fieldAdd.optIsSome()) yield EResult.errs(fieldAdd.optUnwrap());
                    held.add(fieldCv);
                }
                for (int hi = held.size() - 1; hi >= 0; hi--) {
                    var heldCv = held.get(hi);
                    var fullDropOpt = GenAspectDropDynamic.getMaybe(
                            xx, heldCv.value().optUnwrap().valueType());
                    if (fullDropOpt.optIsSome()) {
                        var dropRes = fullDropOpt.optUnwrap().aspectDropDynamicDrop(xx, loc, heldCv);
                        if (dropRes.hasErrors()) yield dropRes.reerr();
                        var dropAdd = b.addCode(loc, dropRes.requireValue("Record::accessOrDropSourceless drop"));
                        if (dropAdd.optIsSome()) yield EResult.errs(dropAdd.optUnwrap());
                    }
                }
                if (accessKey.optIsSome()) {
                    if (accessedOutcome == null) {
                        yield EResult.err(
                                loc,
                                "Field '" + accessKey.optUnwrap().constKeyToCanonical()
                                        + "' not found on record value");
                    }
                    if (b.isEmpty()) yield EResult.ok(new CodeValue(Code.none(loc), accessedOutcome));
                    yield EResult.ok(new CodeValue(Code.target(b.code()), accessedOutcome));
                }
                if (b.isEmpty()) yield EResult.ok(new CodeValue(Code.none(loc), EvalOutcome.NO_VALUE));
                yield EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
            }
            default ->
                throw new IllegalStateException("Record::accessOrDrop: expected a record value, got "
                        + selfCv.value().optUnwrap().getClass());
        };
    }

    @Override
    public String typeDesc() {
        var parts = new TList<String>(fields.size());
        for (var e : fields) {
            var tDesc =
                    switch (e.getValue()) {
                        case RecordField.Dynamic d -> d.type().typeDesc();
                        case RecordField.EvalRes r -> {
                            var innerOpt = r.result().valueOpt();
                            if (innerOpt.optIsSome()
                                    && innerOpt.optUnwrap().value().optIsSome()) {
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
                case RecordField.EvalRes er -> {
                    if (er.result().hasErrors()) {
                        throw new IllegalStateException("Record::valueType: field '"
                                + entry.getKey().constKeyToCanonical() + "' holds errors: "
                                + er.result().errorsOpt().optUnwrap());
                    }
                }
                case RecordField.Dynamic d -> {}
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
                        case RecordField.Dynamic d -> new CompositeField.Slot(TypeHostedConst.of(xx, d.type()));
                        case RecordField.EvalRes er -> new CompositeField.Held(er.result());
                    });
        }
        return new TypeCompositeDynamic(CompositeKind.RECORD, IOrderedMap.from(out));
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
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
        if (key.equals(GenAspectRecord.AspectId)) {
            return Opt.some(new AspectRecordRecord(this));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldRecord(this));
        }
        if (key.equals(GenAspectDropDynamic.AspectId)) {
            return Opt.some(new AspectDropDynamicRecord(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindRecord(this));
        }
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicOf(dynamicForm(xx)));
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
                        case RecordField.Dynamic d -> {
                            var artOpt = erb.mustErMaybeUnreachable(Exporters.exportType(xx, loc, d.type()));
                            if (artOpt.optIsSome())
                                fieldArts.put(key, new ArtifactRecordField(false, artOpt.optUnwrap()));
                        }
                        case RecordField.EvalRes r -> {
                            var cvOpt = erb.mustErMaybeUnreachable(r.result());
                            if (cvOpt.optIsNone()) continue;
                            var cv = cvOpt.optUnwrap();
                            if (cv.value().optIsNone()) {
                                erb.errPush("Record field has no value to serialize");
                                continue;
                            }
                            var artOpt = erb.mustErMaybeUnreachable(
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
                        } catch (RuntimeException e) {
                            return new Result.Err<>(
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
                                    var eRes = ArtifactSupport.independentFinalizeImportArtifact(
                                            xx2, loc2, entry.getValue().artifact());
                                    var ea = eRes.requireValue("Record::finalizer field exporter");
                                    var v = MustCast.mustCast(Value.class, ea);
                                    fields.put(
                                            entry.getKey(),
                                            new RecordField.EvalRes(EResult.ok(
                                                    new CodeValue(Code.none(loc2), EvalOutcome.ofValue(v)))));
                                } else {
                                    var tRes = ArtifactSupport.independentFinalizeImportTypeArtifact(
                                            xx2, loc2, entry.getValue().artifact());
                                    var t = tRes.requireValue("Record::finalizer field type");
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
            var isSlot =
                    switch (entry.getValue()) {
                        case RecordField.Dynamic d -> true;
                        case RecordField.EvalRes held -> false;
                    };
            var otherIsSlot =
                    switch (otherField) {
                        case RecordField.Dynamic d -> true;
                        case RecordField.EvalRes held -> false;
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
                return EResult.err(
                        loc, "Record::typeCastFrom: source missing field '" + key.constKeyToCanonical() + "'");
            }
            var srcField = srcFieldOpt.optUnwrap();
            if (srcField.hasErrors()) {
                converted.put(key, srcField);
                continue;
            }
            var convOpt = erb.mustErCv(Eval.typecheckConvert(
                    xx,
                    loc,
                    recordFieldType(destEntry.getValue()),
                    srcField.requireValue("Record::typeCastFrom source field")));
            if (convOpt.optIsNone()) continue;
            converted.put(key, EResult.ok(convOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(xx.target.targetRecord(xx, loc, cv.code(), converted));
    }

    public static Object hostOf(ExprContext xx, Type declared, Value value) {
        var selfConst = AspectLookup.getMaybe(
                xx, declared, GenTrivialIdentityAspects.TYPE_OBJECT_CONST_IDENTITY, TypeObjectConst.class);
        if (selfConst.optIsSome() && selfConst.optUnwrap().meta().lift() == ObjectLiftKind.SELF) return value;
        var selfDynamic = AspectLookup.getMaybe(
                xx, declared, GenTrivialIdentityAspects.TYPE_OBJECT_DYNAMIC_IDENTITY, TypeObjectDynamic.class);
        if (selfDynamic.optIsSome() && selfDynamic.optUnwrap().meta().lift() == ObjectLiftKind.SELF) return value;
        return switch (value) {
            case ValueObjectConst voc -> voc.data();
            case Expr expr -> new StagedExprCell(expr);
            case Record r -> compositeOf(xx, MustCast.mustCast(Record.class, declared), r);
            case Tuple t -> Tuple.compositeOf(xx, MustCast.mustCast(Tuple.class, declared), t);
            default ->
                throw new IllegalStateException(
                        "imported " + value.getClass().getName() + " has no host form for " + declared.typeDesc());
        };
    }

    public static Object compositeOf(ExprContext xx, Record declared, Record value) {
        var slotTypes = new TOrderedMap<ConstKey, Type>();
        for (var e : declared.fields()) {
            switch (e.getValue()) {
                case RecordField.Dynamic d -> slotTypes.put(e.getKey(), d.type());
                case RecordField.EvalRes held -> {}
            }
        }
        var slotInfo = TypeCompositeDynamic.slotSort(xx, CompositeKind.RECORD, slotTypes);
        var args = new Object[slotInfo.sortedTypes().size()];
        for (var entry : slotInfo.slotOfKey().entrySet()) {
            var key = entry.getKey();
            var field = value.fields().getOpt(key);
            if (field.optIsNone()) {
                throw new IllegalStateException(
                        "Record::compositeOf: imported record has no field '" + key.constKeyToCanonical() + "'");
            }
            var fieldValue =
                    switch (field.optUnwrap()) {
                        case RecordField.EvalRes held ->
                            held.result()
                                    .requireValue("Record::compositeOf field result")
                                    .value()
                                    .optUnwrap();
                        case RecordField.Dynamic d ->
                            throw new IllegalStateException("Record::compositeOf: imported record field '"
                                    + key.constKeyToCanonical() + "' has no value");
                    };
            args[entry.getValue()] = hostOf(xx, slotTypes.getOpt(key).optUnwrap(), fieldValue);
        }
        return CompositeClassEmitter.construct(xx, slotInfo.sortedTypes(), args);
    }

    public static final ExporterRootDelegate DATA_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "record data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactRecordData body;
            try {
                body = ArtifactRecordDataCodec.fromValue(data);
            } catch (RuntimeException e) {
                return EResult.err(loc, "record data: failed to parse ArtifactRecordData: " + e.getMessage());
            }
            var erb = new Erb(loc);
            var declared = erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, body.type()));
            var value = erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, body.value()));
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            return EResult.ok(compositeOf(
                    xx,
                    MustCast.mustCast(Record.class, declared.optUnwrap()),
                    MustCast.mustCast(Record.class, value.optUnwrap())));
        }
    };

    static Type recordFieldType(RecordField f) {
        return switch (f) {
            case RecordField.Dynamic d -> d.type();
            case RecordField.EvalRes er -> {
                var innerOpt = er.result().valueOpt();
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
        switch (cv.value().optUnwrap()) {
            case Record record -> {
                for (var entry : record.fields()) {
                    switch (entry.getValue()) {
                        case RecordField.EvalRes er -> fieldResults.put(entry.getKey(), er.result());
                        case RecordField.Dynamic d ->
                            throw new IllegalStateException("Record::typeCastTo: record value has a Dynamic field");
                    }
                }
            }
            default ->
                throw new IllegalStateException("Record::typeCastTo: expected a record value, got "
                        + cv.value().optUnwrap().getClass());
        }
        var elems = new TList<JavaBytecodeReg>();
        for (var entry : fieldResults.entrySet()) {
            var key = entry.getKey();
            ConstKey.Str keyStr;
            switch (key) {
                case ConstKey.Str ks -> keyStr = ks;
                case ConstKey.Uint u -> {
                    return EResult.err(loc, "Record::typeCastTo: non-string key " + key);
                }
            }
            var elemRes = entry.getValue();
            if (elemRes.hasErrors()) return elemRes.reerr();
            var elemCv = elemRes.requireValue("Record::typeCastTo field");
            if (elemCv.value().optIsNone()) {
                return EResult.err(loc, "Record::typeCastTo: field '" + key.constKeyToCanonical() + "' has no value");
            }
            var fieldCast = elemCv.value().optUnwrap().valueType().typeCastTo(xx, loc, elemCv, destType);
            if (fieldCast.hasErrors()) return fieldCast.reerr();
            var fieldReg = DynUtil.materialize(xx, loc, fieldCast.requireValue("Record::typeCastTo field cast"));
            if (fieldReg.hasErrors()) return fieldReg.reerr();
            elems.add(b.constString(keyStr.value()));
            elems.add(b.reg(fieldReg.requireValue("Record::typeCastTo field reg")));
        }
        var array = b.newObjectArray(elems);
        var out = b.invokeStatic(GenCodegenDescriptors.RECORD_NEW_DYNAMIC, array);
        return EResult.ok(DynUtil.regToValue(b.code(), out, destType));
    }

    @CodegenDescriptor
    public static Record newDynamic(Object[] pairs) {
        var fields = new TOrderedMap<ConstKey, RecordField>();
        for (int i = 0; i < pairs.length; i += 2) {
            var key = new ConstKey.Str((String) pairs[i]);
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
}
