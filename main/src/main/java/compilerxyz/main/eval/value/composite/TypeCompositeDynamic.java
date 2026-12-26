package compilerxyz.main.eval.value.composite;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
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
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicObject;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.ValueDynamicSourceOrigin;
import compilerxyz.main.eval.value.constkey.TypeConstkeyDynamic;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseConst;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectInstantiateDynamic;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactCompositeDataCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6556L)
public record TypeCompositeDynamic(IOrderedMap<ConstKey, CompositeField> fields) implements Aspect, Type {

    public static TypeCompositeDynamic empty() {
        return new TypeCompositeDynamic(IOrderedMap.ofEntries());
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return switch (Exporters.exportType(
                    xx, loc, MustCast.mustCast(TypeCompositeDynamic.class, self).description())) {
                case EResult.Ok<Artifact> result ->
                    EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactJson.encodeArtifact(result.value()))));
                case EResult.Failed<Artifact> result -> result.failedReerr();
            };
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            Artifact artifact;
            try {
                artifact = ArtifactJson.decodeArtifact(data);
            } catch (RuntimeException e) {
                return EResult.err(loc, "composite type: malformed description artifact: " + e.getMessage());
            }
            return switch (ArtifactSupport.importArtifact(xx, loc, artifact)) {
                case EResult.Ok<Object> result ->
                    EResult.ok(MustCast.mustCast(Record.class, result.value()).dynamicForm(xx));
                case EResult.Failed<Object> result -> result.failedReerr();
            };
        }
    };

    public static CodeValue compose(ExprContext xx, Code code, TOrderedMap<ConstKey, EResult<CodeValue>> parts) {
        var anySlot = false;
        for (var entry : parts.entrySet()) {
            var valueOpt = partValue(entry.getValue());
            if (valueOpt.optIsSome() && register(xx, valueOpt.optUnwrap())) {
                anySlot = true;
                break;
            }
        }
        if (!anySlot) return new CodeValue(code, EvalOutcome.ofValue(hostValue(parts)));
        var composite = new TOrderedMap<ConstKey, CompositeField>();
        for (var entry : parts.entrySet()) {
            var part = entry.getValue();
            var valueOpt = partValue(part);
            if (valueOpt.optIsSome() && register(xx, valueOpt.optUnwrap())) {
                composite.put(
                        entry.getKey(),
                        new CompositeField.Slot(valueOpt.optUnwrap().valueType()));
            } else {
                composite.put(entry.getKey(), new CompositeField.Held(part));
            }
        }
        return new CodeValue(
                code,
                EvalOutcome.ofValue(new ValueCompositeDynamic(
                        new TypeCompositeDynamic(IOrderedMap.from(composite)),
                        new CompositeSource.Parts(IOrderedMap.from(parts)))));
    }

    public static boolean register(ExprContext xx, Value value) {
        return GenAspectDynamic.getMaybe(xx, value.valueType()).optIsSome();
    }

    public static Opt<Value> partValue(EResult<CodeValue> part) {
        return switch (part) {
            case EResult.Ok<CodeValue> result -> result.value().value();
            case EResult.Mixed<CodeValue> result -> result.value().value();
            case EResult.Errs<CodeValue> result -> Opt.none();
        };
    }

    public static Value hostValue(TOrderedMap<ConstKey, EResult<CodeValue>> parts) {
        var fields = new TOrderedMap<ConstKey, RecordField>();
        for (var entry : parts.entrySet()) {
            fields.put(entry.getKey(), new RecordField.EvalRes(entry.getValue()));
        }
        return new Record(IOrderedMap.from(fields));
    }

    public static final ExporterRootDelegate DATA_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "composite data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactCompositeData body;
            try {
                body = ArtifactCompositeDataCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("composite data: failed to parse ArtifactCompositeData: " + e.getMessage());
            }
            var erb = new Erb(loc);
            var declared = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.type()));
            var slots = new TOrderedMap<ConstKey, Object>();
            for (var entry : body.slots().entrySet()) {
                var slot = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, entry.getValue()));
                if (slot.optIsSome()) slots.put(entry.getKey(), slot.optUnwrap());
            }
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            var type = MustCast.mustCast(
                    TypeCompositeDynamic.class,
                    TypeForms.registerForm(xx, MustCast.mustCast(Type.class, declared.optUnwrap())));
            var sort = type.slotSort(xx);
            var sortedTypes = sort.sortedTypes();
            if (sortedTypes.size() != slots.size()) {
                throw new CacheDamaged("composite data: " + slots.size() + " slots for " + type.typeDesc());
            }
            var args = new Object[sortedTypes.size()];
            for (var entry : slots.entrySet()) {
                var index = sort.slotOfKey().getOpt(entry.getKey());
                if (index.optIsNone()) {
                    throw new CacheDamaged("composite data: no slot "
                            + entry.getKey().constKeyToCanonical() + " in " + type.typeDesc());
                }
                args[index.optUnwrap()] = entry.getValue();
            }
            return EResult.ok(CompositeClassEmitter.construct(xx, sortedTypes, args));
        }
    };

    CompositeSlots slotSort(ExprContext xx) {
        var slotTypes = slotTypes();
        var descOfKey = new TMap<ConstKey, String>();
        for (var e : slotTypes.entrySet()) {
            descOfKey.put(
                    e.getKey(),
                    CompositeClassEmitter.slotStorage(CompositeClassEmitter.slotDescriptor(xx, e.getValue()))
                            .value());
        }
        var keys = new TList<ConstKey>(slotTypes.size());
        keys.addAll(slotTypes.keySet());
        keys.sort((a, b) -> {
            int c = descOfKey
                    .getOpt(a)
                    .optUnwrap()
                    .compareTo(descOfKey.getOpt(b).optUnwrap());
            if (c != 0) return c;
            return ConstKey.CANONICAL_ORDER.compare(a, b);
        });
        var sortedTypes = new TList<Type>(keys.size());
        var slotOfKey = new TMap<ConstKey, Integer>();
        for (int i = 0; i < keys.size(); i++) {
            sortedTypes.add(slotTypes.getOpt(keys.get(i)).optUnwrap());
            slotOfKey.put(keys.get(i), i);
        }
        return new CompositeSlots(sortedTypes, slotOfKey);
    }

    public static Type fieldType(CompositeField field) {
        return switch (field) {
            case CompositeField.Slot compositeField -> compositeField.type();
            case CompositeField.Held compositeField ->
                switch (compositeField.result()) {
                    case EResult.Ok<CodeValue> result ->
                        result.value().value().optUnwrap().valueType();
                    case EResult.Failed<CodeValue> result ->
                        throw new IllegalStateException("TypeCompositeDynamic held field: " + result.failedErrors());
                };
        };
    }

    public Type description() {
        var out = new TOrderedMap<ConstKey, RecordField>();
        for (var entry : fields) {
            out.put(
                    entry.getKey(),
                    switch (entry.getValue()) {
                        case CompositeField.Slot compositeField -> new RecordField.Dynamic(compositeField.type());
                        case CompositeField.Held compositeField -> new RecordField.EvalRes(compositeField.result());
                    });
        }
        return new Record(IOrderedMap.from(out));
    }

    TOrderedMap<ConstKey, Type> slotTypes() {
        var out = new TOrderedMap<ConstKey, Type>();
        for (var entry : fields) {
            switch (entry.getValue()) {
                case CompositeField.Slot compositeField -> out.put(entry.getKey(), compositeField.type());
                case CompositeField.Held compositeField -> {}
            }
        }
        return out;
    }

    JavaInternalName klass(ExprContext xx) {
        return JavaInternalName.of(
                CompositeClassEmitter.getOrEmit(xx, slotSort(xx).sortedTypes())
                        .getName()
                        .replace('.', '/'));
    }

    public EResult<CodeValue> accessOrDrop(ExprContext xx, QExprId loc, CodeValue selfCv, Opt<ConstKey> accessKey) {
        var self = MustCast.mustCast(ValueCompositeDynamic.class, selfCv.value().optUnwrap());
        return switch (self.source()) {
            case CompositeSource.Parts value -> {
                var b = new JavaBytecodeBuilder(loc);
                var carryRes = b.addCode(loc, selfCv.code());
                if (carryRes.optIsSome()) yield EResult.errs(carryRes.optUnwrap());
                Opt<EvalOutcome> accessed = Opt.none();
                var others = new TList<CodeValue>();
                var partErrors = new TList<ExprErr>();
                for (var entry : value.parts()) {
                    var isAccessed =
                            accessKey.optIsSome() && accessKey.optUnwrap().equals(entry.getKey());
                    CodeValue partCv;
                    switch (entry.getValue()) {
                        case EResult.Ok<CodeValue> result -> partCv = result.value();
                        case EResult.Failed<CodeValue> result -> {
                            partErrors.addAll(result.failedErrors());
                            continue;
                        }
                    }
                    if (isAccessed) {
                        var partType = partCv.value().optUnwrap().valueType();
                        var useCv = partCv;
                        var useConst = GenAspectFieldUseConst.getMaybe(xx, partType);
                        if (useConst.optIsSome()) {
                            switch (useConst.optUnwrap().aspectFieldUseConstFieldUseConst(xx, loc, partCv)) {
                                case EResult.Ok<CodeValue> result -> useCv = result.value();
                                case EResult.Failed<CodeValue> result -> {
                                    yield result.failedReerr();
                                }
                            }
                        }
                        var useAdd = b.addCode(loc, useCv.code());
                        if (useAdd.optIsSome()) yield EResult.errs(useAdd.optUnwrap());
                        accessed = Opt.some(useCv.outcome());
                        continue;
                    }
                    var partAdd = b.addCode(loc, partCv.code());
                    if (partAdd.optIsSome()) yield EResult.errs(partAdd.optUnwrap());
                    others.add(partCv);
                }
                if (!partErrors.isEmpty()) yield EResult.errs(partErrors);
                var dropErrors = new TList<ExprErr>();
                boolean dropEnded = false;
                for (int i = others.size() - 1; i >= 0 && !dropEnded; i--) {
                    var other = others.get(i);
                    var drop = GenAspectDropDynamic.getMaybe(
                            xx, other.value().optUnwrap().valueType());
                    if (drop.optIsNone()) continue;
                    CodeValue dropCv;
                    switch (drop.optUnwrap().aspectDropDynamicDrop(xx, loc, other)) {
                        case EResult.Ok<CodeValue> result -> dropCv = result.value();
                        case EResult.Failed<CodeValue> result -> {
                            dropErrors.addAll(result.failedErrors());
                            continue;
                        }
                    }
                    var dropAdd = b.addCode(loc, dropCv.code());
                    if (dropAdd.optIsSome()) dropErrors.addAll(dropAdd.optUnwrap());
                    dropEnded = dropCv.controlEnded();
                }
                if (!dropErrors.isEmpty()) yield EResult.errs(dropErrors);
                Opt<EvalOutcome> outcome;
                if (dropEnded) {
                    outcome = Opt.some(EvalOutcome.CONTROL_ENDED);
                } else if (accessKey.optIsSome()) {
                    outcome = accessed;
                } else {
                    outcome = Opt.some(EvalOutcome.NO_VALUE);
                }
                if (outcome.optIsNone()) {
                    yield EResult.err(loc, "Field '" + accessKey.optUnwrap().constKeyToCanonical() + "' not found");
                }
                yield EResult.ok(new CodeValue(
                        b.isEmpty() ? Code.none(loc) : Code.target(CodeDynamic.MEMBER, b.code()), outcome.optUnwrap()));
            }
            case CompositeSource.Whole value -> {
                var sort = slotSort(xx);
                var klass = klass(xx);
                if (accessKey.optIsNone()) {
                    var out = new JavaBytecodeBuilder(loc);
                    var keys = new TList<ConstKey>(fields.size());
                    keys.addAll(fields.keys());
                    var dropErrors = new TList<ExprErr>();
                    boolean dropEnded = false;
                    for (int i = keys.size() - 1; i >= 0 && !dropEnded; i--) {
                        var key = keys.get(i);
                        switch (fields.getOpt(key).optUnwrap()) {
                            case CompositeField.Held compositeField -> {
                                CodeValue heldCv;
                                switch (compositeField.result()) {
                                    case EResult.Ok<CodeValue> result -> heldCv = result.value();
                                    case EResult.Failed<CodeValue> result -> {
                                        dropErrors.addAll(result.failedErrors());
                                        continue;
                                    }
                                }
                                Opt<CodeValue> heldDrop;
                                switch (Eval.dropValue(xx, loc, heldCv)) {
                                    case EResult.Ok<Opt<CodeValue>> result -> heldDrop = result.value();
                                    case EResult.Failed<Opt<CodeValue>> result -> {
                                        dropErrors.addAll(result.failedErrors());
                                        continue;
                                    }
                                }
                                var heldAdd = out.addCode(loc, heldCv.code());
                                if (heldAdd.optIsSome()) yield EResult.errs(heldAdd.optUnwrap());
                                if (heldDrop.optIsNone()) continue;
                                var dropAdd =
                                        out.addCode(loc, heldDrop.optUnwrap().code());
                                if (dropAdd.optIsSome()) yield EResult.errs(dropAdd.optUnwrap());
                                dropEnded = heldDrop.optUnwrap().controlEnded();
                            }
                            case CompositeField.Slot compositeField -> {
                                var drop = GenAspectDropDynamic.getMaybe(xx, compositeField.type());
                                if (drop.optIsNone()) continue;
                                var access = new JavaBytecodeBuilder(loc);
                                var child = CompositeClassEmitter.slotRead(
                                        access,
                                        klass,
                                        CompositeClassEmitter.slotFieldName(
                                                sort.slotOfKey().getOpt(key).optUnwrap()),
                                        CompositeClassEmitter.slotDescriptor(xx, compositeField.type()),
                                        DynUtil.sourceReg(
                                                access, value.source(), JavaDataDescriptor.fromInternalName(klass)));
                                CodeValue dropCv;
                                switch (drop.optUnwrap()
                                        .aspectDropDynamicDrop(
                                                xx,
                                                loc,
                                                DynUtil.regToValue(xx, access.code(), child, compositeField.type()))) {
                                    case EResult.Ok<CodeValue> result -> dropCv = result.value();
                                    case EResult.Failed<CodeValue> result -> {
                                        dropErrors.addAll(result.failedErrors());
                                        continue;
                                    }
                                }
                                out.add(access.code());
                                var dropAdd = out.addCode(loc, dropCv.code());
                                if (dropAdd.optIsSome()) yield EResult.errs(dropAdd.optUnwrap());
                                dropEnded = dropCv.controlEnded();
                            }
                        }
                    }
                    if (!dropErrors.isEmpty()) yield EResult.errs(dropErrors);
                    yield EResult.ok(new CodeValue(
                            out.isEmpty() ? Code.none(loc) : Code.target(CodeDynamic.MEMBER, out.code()),
                            dropEnded ? EvalOutcome.CONTROL_ENDED : EvalOutcome.NO_VALUE));
                }
                var key = accessKey.optUnwrap();
                var fieldOpt = fields.getOpt(key);
                if (fieldOpt.optIsNone()) {
                    yield EResult.err(loc, "Field '" + key.constKeyToCanonical() + "' not found on " + typeDesc());
                }
                yield switch (fieldOpt.optUnwrap()) {
                    case CompositeField.Held compositeField ->
                        switch (compositeField.result()) {
                            case EResult.Ok<CodeValue> result ->
                                switch (Eval.codeConcat(
                                        xx, loc, selfCv.code(), result.value().code())) {
                                    case EResult.Ok<Code> resultVariant ->
                                        EResult.ok(new CodeValue(
                                                resultVariant.value(),
                                                result.value().outcome()));
                                    case EResult.Failed<Code> resultVariant -> resultVariant.failedReerr();
                                };
                            case EResult.Failed<CodeValue> result -> result.failedReerr();
                        };
                    case CompositeField.Slot compositeField -> {
                        var erb = new Erb(loc);
                        var use = erb.mustEr(GenAspectFieldUseDynamic.get(xx, loc, compositeField.type()));
                        if (use.optIsNone()) yield erb.failed();
                        var childSource = new ValueDynamicSource.Field(
                                value.source(),
                                klass,
                                CompositeClassEmitter.slotFieldName(
                                        sort.slotOfKey().getOpt(key).optUnwrap()),
                                CompositeClassEmitter.slotDescriptor(xx, compositeField.type()));
                        var useCvOpt =
                                erb.mustEr(use.optUnwrap().aspectFieldUseDynamicFieldUseDynamic(xx, loc, childSource));
                        if (useCvOpt.optIsNone()) yield erb.failed();
                        var useCv = useCvOpt.optUnwrap();
                        var code = erb.mustEr(Eval.codeConcat(xx, loc, selfCv.code(), useCv.code()));
                        if (code.optIsNone()) yield erb.failed();
                        yield EResult.ok(new CodeValue(code.optUnwrap(), useCv.outcome()));
                    }
                };
            }
        };
    }

    public TOrderedMap<ConstKey, EResult<CodeValue>> takeParts(ExprContext xx, QExprId loc, Value value) {
        return switch (MustCast.mustCast(ValueCompositeDynamic.class, value).source()) {
            case CompositeSource.Parts compositeSource -> {
                var out = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                for (var entry : compositeSource.parts()) out.put(entry.getKey(), entry.getValue());
                yield out;
            }
            case CompositeSource.Whole compositeSource -> {
                var sourcedCv = new CodeValue(Code.none(loc), EvalOutcome.ofValue(value));
                var out = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                for (var key : fields.keys()) out.put(key, accessOrDrop(xx, loc, sourcedCv, Opt.some(key)));
                yield out;
            }
        };
    }

    public EResult<CodeValue> instantiate(ExprContext xx, QExprId loc, CodeValue cv) {
        var self = MustCast.mustCast(ValueCompositeDynamic.class, cv.value().optUnwrap());
        CompositeSource.Parts components;
        switch (self.source()) {
            case CompositeSource.Whole compositeSource -> {
                return EResult.ok(cv);
            }
            case CompositeSource.Parts compositeSource -> components = compositeSource;
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var sort = slotSort(xx);
        var regs = new JavaBytecodeReg[sort.sortedTypes().size()];
        var erb = new Erb(loc);
        for (var entry : fields) {
            switch (entry.getValue()) {
                case CompositeField.Held compositeField -> {}
                case CompositeField.Slot compositeField -> {
                    var part = components.parts().getOpt(entry.getKey()).optUnwrap();
                    var partCv = erb.mustEr(part);
                    if (partCv.optIsNone()) continue;
                    var reg = erb.mustEr(DynUtil.materialize(xx, loc, partCv.optUnwrap()));
                    if (reg.optIsNone()) continue;
                    regs[sort.slotOfKey().getOpt(entry.getKey()).optUnwrap()] = b.reg(reg.optUnwrap());
                }
            }
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var sortedTypes = sort.sortedTypes();
        var klass = JavaInternalName.of(
                CompositeClassEmitter.getOrEmit(xx, sortedTypes).getName().replace('.', '/'));
        var obj = b.newInstance(klass, JavaMethodDescriptor.VOID_NOARGS, new TList<>());
        for (int i = 0; i < sortedTypes.size(); i++) {
            CompositeClassEmitter.slotWrite(
                    b,
                    klass,
                    CompositeClassEmitter.slotFieldName(i),
                    CompositeClassEmitter.slotDescriptor(xx, sortedTypes.get(i)),
                    obj,
                    regs[i]);
        }
        return EResult.ok(new CodeValue(
                Code.target(CodeDynamic.MEMBER, b.code()),
                EvalOutcome.ofValue(new ValueCompositeDynamic(
                        self.type(),
                        new CompositeSource.Whole(
                                new ValueDynamicSource.Reg(obj, new ValueDynamicSourceOrigin.Temporary()))))));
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
        for (var entry : fields) {
            var held = switch (entry.getValue()) {
                case CompositeField.Slot compositeField -> "";
                case CompositeField.Held compositeField -> "held ";
            };
            var desc = held
                    + switch (entry.getValue()) {
                        case CompositeField.Slot compositeField ->
                            compositeField.type().typeDesc();
                        case CompositeField.Held compositeField ->
                            partValue(compositeField.result())
                                    .optMap(v -> v.valueType().typeDesc())
                                    .optUnwrapOr("?");
                    };
            parts.add(entry.getKey().constKeyToCanonical() + ": " + desc);
        }
        return "record(" + String.join(", ", parts) + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectRecord.AspectId)) {
            return Opt.some(new AspectRecordCompositeDynamic(this));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldCompositeDynamic(this));
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(new AspectSetCompositeDynamic(this));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectDropDynamic.AspectId)) {
            return Opt.some(new AspectDropDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicObject(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(new AspectConsumeDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectInstantiateDynamic.AspectId)) {
            return Opt.some(new AspectInstantiateDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindCompositeDynamic(this));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(new AspectBindDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindCompositeDynamic(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(new AspectArtifactCompositeDynamic(this));
        }
        if (key.equals(GenAspectLift.AspectId)) {
            for (var slot : slotTypes().values()) {
                if (GenAspectLift.getMaybe(xx, slot).optIsNone()) return Opt.none();
            }
            return Opt.some(new AspectLiftCompositeDynamic(this));
        }
        return Opt.none();
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(
                xx, other, GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY, TypeCompositeDynamic.class);
        if (oOpt.optIsNone()) return false;
        var o = oOpt.optUnwrap();
        if (o.fields.size() != fields.size()) return false;
        for (var entry : fields) {
            var otherOpt = o.fields.getOpt(entry.getKey());
            if (otherOpt.optIsNone()) return false;
            var isSlot = switch (entry.getValue()) {
                case CompositeField.Slot compositeField -> true;
                case CompositeField.Held compositeField -> false;
            };
            var otherIsSlot = switch (otherOpt.optUnwrap()) {
                case CompositeField.Slot compositeField -> true;
                case CompositeField.Held compositeField -> false;
            };
            if (isSlot != otherIsSlot) return false;
            if (!fieldType(entry.getValue()).typeIsEqual(xx, fieldType(otherOpt.optUnwrap()))) return false;
        }
        return true;
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        var src = GenAspectRecord.getMaybe(xx, sourceType);
        if (src.optIsNone()) return false;
        var srcTypes = src.optUnwrap().aspectRecordFieldTypes();
        if (srcTypes.size() != fields.size()) return false;
        for (var k : fields.keys()) {
            if (srcTypes.getOpt(k).optIsNone()) return false;
        }
        return true;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        var value = cv.value().optUnwrap();
        var sourceType = value.valueType();
        shared:
        {
            var source = AspectLookup.getMaybe(
                    xx,
                    sourceType,
                    GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY,
                    TypeCompositeDynamic.class);
            if (source.optIsNone()) break shared;
            ValueDynamicSource whole;
            switch (MustCast.mustCast(ValueCompositeDynamic.class, value).source()) {
                case CompositeSource.Parts compositeSource -> {
                    break shared;
                }
                case CompositeSource.Whole compositeSource -> whole = compositeSource.source();
            }
            var sourceFields = source.optUnwrap().fields;
            if (sourceFields.size() != fields.size()) break shared;
            var retyped = new TOrderedMap<ConstKey, CompositeField>();
            for (var entry : fields) {
                var sourceField = sourceFields.getOpt(entry.getKey());
                if (sourceField.optIsNone()) break shared;
                switch (entry.getValue()) {
                    case CompositeField.Slot dest -> {
                        switch (sourceField.optUnwrap()) {
                            case CompositeField.Slot src -> {
                                if (!CompositeClassEmitter.slotDescriptor(xx, src.type())
                                        .value()
                                        .equals(CompositeClassEmitter.slotDescriptor(xx, dest.type())
                                                .value())) {
                                    break shared;
                                }
                                retyped.put(entry.getKey(), dest);
                            }
                            case CompositeField.Held src -> {
                                break shared;
                            }
                        }
                    }
                    case CompositeField.Held dest -> {
                        switch (sourceField.optUnwrap()) {
                            case CompositeField.Slot src -> {
                                break shared;
                            }
                            case CompositeField.Held src -> retyped.put(entry.getKey(), src);
                        }
                    }
                }
            }
            return EResult.ok(new CodeValue(
                    cv.code(),
                    EvalOutcome.ofValue(new ValueCompositeDynamic(
                            new TypeCompositeDynamic(IOrderedMap.from(retyped)), new CompositeSource.Whole(whole)))));
        }
        var sourceParts = GenAspectRecord.getMaybe(xx, sourceType).optUnwrap().aspectRecordTakeFields(xx, loc, value);
        var erb = new Erb(loc);
        var converted = new TOrderedMap<ConstKey, CompositeField>();
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : fields) {
            var key = entry.getKey();
            var part = sourceParts.getOpt(key);
            if (part.optIsNone()) {
                erb.errPush("missing field '" + key.constKeyToCanonical() + "' for " + typeDesc());
                continue;
            }
            var partCv = erb.mustEr(part.optUnwrap());
            if (partCv.optIsNone()) continue;
            switch (entry.getValue()) {
                case CompositeField.Slot compositeField -> {
                    var conv = erb.mustErCv(Eval.typecheckConvert(xx, loc, compositeField.type(), partCv.optUnwrap()));
                    if (conv.optIsNone()) continue;
                    parts.put(key, EResult.ok(conv.optUnwrap()));
                    converted.put(key, compositeField);
                }
                case CompositeField.Held compositeField -> {
                    var conv =
                            erb.mustErCv(Eval.typecheckConvert(xx, loc, fieldType(compositeField), partCv.optUnwrap()));
                    if (conv.optIsNone()) continue;
                    parts.put(key, EResult.ok(conv.optUnwrap()));
                    converted.put(key, new CompositeField.Held(EResult.ok(conv.optUnwrap())));
                }
            }
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(new CodeValue(
                cv.code(),
                EvalOutcome.ofValue(new ValueCompositeDynamic(
                        new TypeCompositeDynamic(IOrderedMap.from(converted)),
                        new CompositeSource.Parts(IOrderedMap.from(parts))))));
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_IDENTITY).optIsNone()) return false;
        for (var entry : fields) {
            if (!fieldType(entry.getValue()).typeCanCastTo(xx, loc, destType)) return false;
        }
        return true;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var parts = takeParts(xx, loc, cv.value().optUnwrap());
        var elems = new TList<JavaBytecodeReg>();
        var erb = new Erb(loc);
        for (var entry : parts.entrySet()) {
            var partOpt = erb.mustEr(entry.getValue());
            if (partOpt.optIsNone()) continue;
            var partCv = partOpt.optUnwrap();
            var partCast = erb.mustEr(partCv.value().optUnwrap().valueType().typeCastTo(xx, loc, partCv, destType));
            if (partCast.optIsNone()) continue;
            var partReg = erb.mustEr(DynUtil.materialize(xx, loc, partCast.optUnwrap()));
            var keyReg = erb.mustEr(TypeConstkeyDynamic.emitKey(xx, loc, b, entry.getKey()));
            if (partReg.optIsNone() || keyReg.optIsNone()) continue;
            elems.add(keyReg.optUnwrap());
            elems.add(b.reg(partReg.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var array = b.newObjectArray(elems);
        var out = b.invokeStatic(GenCodegenDescriptors.RECORD_NEW_DYNAMIC, array);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, destType));
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.COMPOSITE_DYNAMIC);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        var selfTypes = new TOrderedMap<ConstKey, Type>();
        for (var entry : fields) selfTypes.put(entry.getKey(), fieldType(entry.getValue()));
        return Record.typeMergeFieldWise(xx, loc, this, selfTypes, others);
    }
}
