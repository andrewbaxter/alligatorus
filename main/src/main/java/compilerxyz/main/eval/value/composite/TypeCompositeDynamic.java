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
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.eval.value.tuple.Tuple;
import compilerxyz.main.eval.value.tuple.TupleElement;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectElementUseConst;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseConst;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectTuple;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactCompositeDataCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Comparator;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6556L)
public record TypeCompositeDynamic(CompositeKind kind, IOrderedMap<ConstKey, CompositeField> fields)
        implements Aspect, Type {

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var description = Exporters.exportType(
                    xx, loc, MustCast.mustCast(TypeCompositeDynamic.class, self).description());
            if (description.hasErrors()) return description.reerr();
            return EResult.ok(new Artifact.Inline(makeBody.apply(
                    ArtifactJson.encodeArtifact(description.requireValue("TypeCompositeDynamic export description")))));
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
            var imported = ArtifactSupport.importArtifact(xx, loc, artifact);
            if (imported.hasErrors()) return imported.reerr();
            return switch (imported.requireValue("TypeCompositeDynamic import description")) {
                case Record r -> EResult.ok(r.dynamicForm(xx));
                case Tuple t -> EResult.ok(t.dynamicForm(xx));
                default -> EResult.err(loc, "composite type: description is not a record or tuple type");
            };
        }
    };

    public static CodeValue compose(
            ExprContext xx, Code code, CompositeKind kind, TOrderedMap<ConstKey, EResult<CodeValue>> parts) {
        var composite = new TOrderedMap<ConstKey, CompositeField>();
        var anySlot = false;
        for (var entry : parts.entrySet()) {
            var part = entry.getValue();
            var valueOpt = partValue(part);
            if (valueOpt.optIsSome() && register(xx, valueOpt.optUnwrap())) {
                composite.put(
                        entry.getKey(),
                        new CompositeField.Slot(valueOpt.optUnwrap().valueType()));
                anySlot = true;
            } else {
                composite.put(entry.getKey(), new CompositeField.Held(part));
            }
        }
        if (!anySlot) return new CodeValue(code, EvalOutcome.ofValue(hostValue(kind, parts)));
        return new CodeValue(
                code,
                EvalOutcome.ofValue(new ValueCompositeDynamic(
                        new TypeCompositeDynamic(kind, IOrderedMap.from(composite)), IOrderedMap.from(parts))));
    }

    public static boolean register(ExprContext xx, Value value) {
        return GenAspectDynamic.getMaybe(xx, value.valueType()).optIsSome();
    }

    private static Opt<Value> partValue(EResult<CodeValue> part) {
        var cv = part.valueOpt();
        return cv.optIsSome() ? cv.optUnwrap().value() : Opt.none();
    }

    public static Value hostValue(CompositeKind kind, TOrderedMap<ConstKey, EResult<CodeValue>> parts) {
        return switch (kind) {
            case RECORD -> {
                var fields = new TOrderedMap<ConstKey, RecordField>();
                for (var entry : parts.entrySet()) {
                    fields.put(entry.getKey(), new RecordField.EvalRes(entry.getValue()));
                }
                yield new Record(IOrderedMap.from(fields));
            }
            case TUPLE -> {
                var elements = new TList<TupleElement>(parts.size());
                for (var part : parts.values()) elements.add(new TupleElement.EvalRes(part));
                yield new Tuple(IList.from(elements));
            }
        };
    }

    public static TOrderedMap<ConstKey, EResult<CodeValue>> indexed(TList<EResult<CodeValue>> elements) {
        var out = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (int i = 0; i < elements.size(); i++) out.put(new ConstKey.Uint(i), elements.get(i));
        return out;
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
            var declared = erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, body.type()));
            var slots = new TOrderedMap<ConstKey, Object>();
            for (var entry : body.slots().entrySet()) {
                var slot = erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, entry.getValue()));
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
        Comparator<ConstKey> keyOrder =
                switch (kind) {
                    case RECORD -> ConstKey.CANONICAL_ORDER;
                    case TUPLE ->
                        Comparator.comparingLong(
                                k -> MustCast.mustCast(ConstKey.Uint.class, k).value());
                };
        var descOfKey = new TMap<ConstKey, String>();
        for (var e : slotTypes.entrySet()) {
            descOfKey.put(
                    e.getKey(),
                    CompositeClassEmitter.slotDescriptor(xx, e.getValue()).value());
        }
        var keys = new TList<ConstKey>(slotTypes.size());
        keys.addAll(slotTypes.keySet());
        keys.sort((a, b) -> {
            int c = descOfKey
                    .getOpt(a)
                    .optUnwrap()
                    .compareTo(descOfKey.getOpt(b).optUnwrap());
            if (c != 0) return c;
            return keyOrder.compare(a, b);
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
            case CompositeField.Slot s -> s.type();
            case CompositeField.Held h ->
                h.result()
                        .requireValue("TypeCompositeDynamic held field")
                        .value()
                        .optUnwrap()
                        .valueType();
        };
    }

    public Type description() {
        return switch (kind) {
            case RECORD -> {
                var out = new TOrderedMap<ConstKey, RecordField>();
                for (var entry : fields) {
                    out.put(
                            entry.getKey(),
                            switch (entry.getValue()) {
                                case CompositeField.Slot s -> new RecordField.Dynamic(s.type());
                                case CompositeField.Held h -> new RecordField.EvalRes(h.result());
                            });
                }
                yield new Record(IOrderedMap.from(out));
            }
            case TUPLE -> {
                var out = new TList<TupleElement>(fields.size());
                for (var entry : fields) {
                    out.add(
                            switch (entry.getValue()) {
                                case CompositeField.Slot s -> new TupleElement.Dynamic(s.type());
                                case CompositeField.Held h -> new TupleElement.EvalRes(h.result());
                            });
                }
                yield new Tuple(IList.from(out));
            }
        };
    }

    TOrderedMap<ConstKey, Type> slotTypes() {
        var out = new TOrderedMap<ConstKey, Type>();
        for (var entry : fields) {
            switch (entry.getValue()) {
                case CompositeField.Slot s -> out.put(entry.getKey(), s.type());
                case CompositeField.Held h -> {}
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
        return switch (selfCv.value().optUnwrap()) {
            case ValueCompositeDynamic components -> {
                var b = new JavaBytecodeBuilder(loc);
                var carryRes = b.addCode(loc, selfCv.code());
                if (carryRes.optIsSome()) yield EResult.errs(carryRes.optUnwrap());
                Opt<EvalOutcome> accessed = Opt.none();
                var others = new TList<CodeValue>();
                for (var entry : components.parts()) {
                    var isAccessed =
                            accessKey.optIsSome() && accessKey.optUnwrap().equals(entry.getKey());
                    var res = entry.getValue();
                    if (res.hasErrors()) {
                        if (isAccessed) yield res.reerr();
                        continue;
                    }
                    var partCv = res.requireValue("TypeCompositeDynamic::accessOrDrop part");
                    if (isAccessed) {
                        var partType = partCv.value().optUnwrap().valueType();
                        var useCv = partCv;
                        switch (kind) {
                            case RECORD -> {
                                var useConst = GenAspectFieldUseConst.getMaybe(xx, partType);
                                if (useConst.optIsSome()) {
                                    var useRes = useConst.optUnwrap().aspectFieldUseConstFieldUseConst(xx, loc, partCv);
                                    if (useRes.hasErrors()) yield useRes.reerr();
                                    useCv = useRes.requireValue("TypeCompositeDynamic::accessOrDrop field use");
                                }
                            }
                            case TUPLE -> {
                                var useConst = GenAspectElementUseConst.getMaybe(xx, partType);
                                if (useConst.optIsSome()) {
                                    var useRes =
                                            useConst.optUnwrap().aspectElementUseConstElementUseConst(xx, loc, partCv);
                                    if (useRes.hasErrors()) yield useRes.reerr();
                                    useCv = useRes.requireValue("TypeCompositeDynamic::accessOrDrop element use");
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
                for (int i = others.size() - 1; i >= 0; i--) {
                    var other = others.get(i);
                    var drop = GenAspectDropDynamic.getMaybe(
                            xx, other.value().optUnwrap().valueType());
                    if (drop.optIsNone()) continue;
                    var dropRes = drop.optUnwrap().aspectDropDynamicDrop(xx, loc, other);
                    if (dropRes.hasErrors()) yield dropRes.reerr();
                    var dropAdd = b.addCode(loc, dropRes.requireValue("TypeCompositeDynamic::accessOrDrop drop"));
                    if (dropAdd.optIsSome()) yield EResult.errs(dropAdd.optUnwrap());
                }
                var outcome = accessKey.optIsSome() ? accessed : Opt.some((EvalOutcome) EvalOutcome.NO_VALUE);
                if (outcome.optIsNone()) {
                    yield EResult.err(loc, "Field '" + accessKey.optUnwrap().constKeyToCanonical() + "' not found");
                }
                yield EResult.ok(
                        new CodeValue(b.isEmpty() ? Code.none(loc) : Code.target(b.code()), outcome.optUnwrap()));
            }
            case ValueDynamic sourced -> {
                var sort = slotSort(xx);
                var klass = klass(xx);
                if (accessKey.optIsNone()) {
                    var out = new JavaBytecodeBuilder(loc);
                    var keys = new TList<ConstKey>(fields.size());
                    keys.addAll(fields.keys());
                    for (int i = keys.size() - 1; i >= 0; i--) {
                        var key = keys.get(i);
                        switch (fields.getOpt(key).optUnwrap()) {
                            case CompositeField.Held held -> {
                                if (held.result().hasErrors())
                                    yield held.result().reerr();
                                var heldCv = held.result().requireValue("TypeCompositeDynamic::drop held");
                                var heldDrop = Eval.dropValue(xx, loc, heldCv);
                                if (heldDrop.hasErrors()) yield heldDrop.reerr();
                                var heldAdd = out.addCode(loc, heldCv.code());
                                if (heldAdd.optIsSome()) yield EResult.errs(heldAdd.optUnwrap());
                                var dropAdd =
                                        out.addCode(loc, heldDrop.requireValue("TypeCompositeDynamic::drop held"));
                                if (dropAdd.optIsSome()) yield EResult.errs(dropAdd.optUnwrap());
                            }
                            case CompositeField.Slot slot -> {
                                var drop = GenAspectDropDynamic.getMaybe(xx, slot.type());
                                if (drop.optIsNone()) continue;
                                var access = new JavaBytecodeBuilder(loc);
                                var child = access.getField(
                                        klass,
                                        CompositeClassEmitter.slotFieldName(
                                                sort.slotOfKey().getOpt(key).optUnwrap()),
                                        CompositeClassEmitter.slotDescriptor(xx, slot.type()),
                                        DynUtil.sourceReg(
                                                access, sourced.source(), JavaDataDescriptor.fromInternalName(klass)));
                                var dropRes = drop.optUnwrap()
                                        .aspectDropDynamicDrop(
                                                xx, loc, DynUtil.regToValue(access.code(), child, slot.type()));
                                if (dropRes.hasErrors()) yield dropRes.reerr();
                                out.add(access.code());
                                var dropAdd = out.addCode(loc, dropRes.requireValue("TypeCompositeDynamic::drop slot"));
                                if (dropAdd.optIsSome()) yield EResult.errs(dropAdd.optUnwrap());
                            }
                        }
                    }
                    yield EResult.ok(new CodeValue(
                            out.isEmpty() ? Code.none(loc) : Code.target(out.code()), EvalOutcome.NO_VALUE));
                }
                var key = accessKey.optUnwrap();
                var fieldOpt = fields.getOpt(key);
                if (fieldOpt.optIsNone()) {
                    yield EResult.err(loc, "Field '" + key.constKeyToCanonical() + "' not found on " + typeDesc());
                }
                yield switch (fieldOpt.optUnwrap()) {
                    case CompositeField.Held held -> {
                        if (held.result().hasErrors()) yield held.result().reerr();
                        var heldCv = held.result().requireValue("TypeCompositeDynamic::access held");
                        var code = Eval.codeConcat(xx, loc, selfCv.code(), heldCv.code());
                        if (code.hasErrors()) yield code.reerr();
                        yield EResult.ok(new CodeValue(
                                code.requireValue("TypeCompositeDynamic::access held code"), heldCv.outcome()));
                    }
                    case CompositeField.Slot slot -> {
                        var use = GenAspectFieldUseDynamic.get(xx, loc, slot.type());
                        if (use.hasErrors()) yield use.reerr();
                        var childSource = new ValueDynamicSource.Field(
                                sourced.source(),
                                klass,
                                CompositeClassEmitter.slotFieldName(
                                        sort.slotOfKey().getOpt(key).optUnwrap()),
                                CompositeClassEmitter.slotDescriptor(xx, slot.type()));
                        var useRes = use.requireValue("TypeCompositeDynamic::access field use")
                                .aspectFieldUseDynamicFieldUseDynamic(xx, loc, childSource);
                        if (useRes.hasErrors()) yield useRes.reerr();
                        var useCv = useRes.requireValue("TypeCompositeDynamic::access slot");
                        var code = Eval.codeConcat(xx, loc, selfCv.code(), useCv.code());
                        if (code.hasErrors()) yield code.reerr();
                        yield EResult.ok(new CodeValue(
                                code.requireValue("TypeCompositeDynamic::access slot code"), useCv.outcome()));
                    }
                };
            }
            default ->
                throw new IllegalStateException("TypeCompositeDynamic::accessOrDrop: unexpected value "
                        + selfCv.value().optUnwrap().getClass());
        };
    }

    public TOrderedMap<ConstKey, EResult<CodeValue>> takeParts(ExprContext xx, QExprId loc, Value value) {
        return switch (value) {
            case ValueCompositeDynamic components -> {
                var out = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                for (var entry : components.parts()) out.put(entry.getKey(), entry.getValue());
                yield out;
            }
            default -> {
                var sourcedCv = new CodeValue(Code.none(loc), EvalOutcome.ofValue(value));
                var out = new TOrderedMap<ConstKey, EResult<CodeValue>>();
                for (var key : fields.keys()) out.put(key, accessOrDrop(xx, loc, sourcedCv, Opt.some(key)));
                yield out;
            }
        };
    }

    public EResult<CodeValue> instantiate(ExprContext xx, QExprId loc, CodeValue cv) {
        var componentsOpt =
                switch (cv.value().optUnwrap()) {
                    case ValueCompositeDynamic c -> Opt.some(c);
                    default -> Opt.<ValueCompositeDynamic>none();
                };
        if (componentsOpt.optIsNone()) return EResult.ok(cv);
        var components = componentsOpt.optUnwrap();
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var sort = slotSort(xx);
        var ctorArgs = new TList<JavaDataDescriptor>(sort.sortedTypes().size());
        for (var t : sort.sortedTypes()) ctorArgs.add(CompositeClassEmitter.slotDescriptor(xx, t));
        var constructorDesc = JavaMethodDescriptor.fromConstructorParts(ctorArgs);
        var regs = new JavaBytecodeReg[sort.sortedTypes().size()];
        var erb = new Erb(loc);
        for (var entry : fields) {
            switch (entry.getValue()) {
                case CompositeField.Held held -> {}
                case CompositeField.Slot slot -> {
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
        var obj = b.newInstance(klass(xx), constructorDesc, regs);
        return EResult.ok(new CodeValue(
                Code.target(b.code()), EvalOutcome.ofValue(new ValueDynamic(new ValueDynamicSource.Reg(obj), this))));
    }

    @Override
    public String typeDesc() {
        var parts = new TList<String>(fields.size());
        for (var entry : fields) {
            var held =
                    switch (entry.getValue()) {
                        case CompositeField.Slot s -> "";
                        case CompositeField.Held h -> "held ";
                    };
            var desc = held
                    + switch (entry.getValue()) {
                        case CompositeField.Slot s -> s.type().typeDesc();
                        case CompositeField.Held h ->
                            partValue(h.result())
                                    .optMap(v -> v.valueType().typeDesc())
                                    .optUnwrapOr("?");
                    };
            parts.add(
                    switch (kind) {
                        case RECORD -> entry.getKey().constKeyToCanonical() + ": " + desc;
                        case TUPLE -> desc;
                    });
        }
        return switch (kind) {
                    case RECORD -> "record";
                    case TUPLE -> "tuple";
                }
                + "(" + String.join(", ", parts) + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectRecord.AspectId)) {
            return switch (kind) {
                case RECORD -> Opt.some(new AspectRecordCompositeDynamic(this));
                case TUPLE -> Opt.none();
            };
        }
        if (key.equals(GenAspectTuple.AspectId)) {
            return switch (kind) {
                case RECORD -> Opt.none();
                case TUPLE -> Opt.some(new AspectTupleCompositeDynamic(this));
            };
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldCompositeDynamic(this));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectDropDynamic.AspectId)) {
            return Opt.some(new AspectDropDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(new AspectConsumeDynamicCompositeDynamic(this));
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicCompositeDynamic(this));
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
        if (o.kind != kind || o.fields.size() != fields.size()) return false;
        for (var entry : fields) {
            var otherOpt = o.fields.getOpt(entry.getKey());
            if (otherOpt.optIsNone()) return false;
            var isSlot =
                    switch (entry.getValue()) {
                        case CompositeField.Slot s -> true;
                        case CompositeField.Held h -> false;
                    };
            var otherIsSlot =
                    switch (otherOpt.optUnwrap()) {
                        case CompositeField.Slot s -> true;
                        case CompositeField.Held h -> false;
                    };
            if (isSlot != otherIsSlot) return false;
            if (!fieldType(entry.getValue()).typeIsEqual(xx, fieldType(otherOpt.optUnwrap()))) return false;
        }
        return true;
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return switch (kind) {
            case RECORD -> {
                var src = GenAspectRecord.getMaybe(xx, sourceType);
                if (src.optIsNone()) yield false;
                var srcTypes = src.optUnwrap().aspectRecordFieldTypes();
                if (srcTypes.size() != fields.size()) yield false;
                for (var k : fields.keys()) {
                    if (srcTypes.getOpt(k).optIsNone()) yield false;
                }
                yield true;
            }
            case TUPLE -> {
                var src = GenAspectTuple.getMaybe(xx, sourceType);
                yield src.optIsSome()
                        && src.optUnwrap().aspectTupleElementTypes().size() == fields.size();
            }
        };
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        var value = cv.value().optUnwrap();
        var sourceType = value.valueType();
        shared:
        {
            var sourced =
                    switch (value) {
                        case ValueDynamic vd -> Opt.some(vd);
                        default -> Opt.<ValueDynamic>none();
                    };
            if (sourced.optIsNone()) break shared;
            var source = AspectLookup.getMaybe(
                    xx,
                    sourced.optUnwrap().type(),
                    GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY,
                    TypeCompositeDynamic.class);
            if (source.optIsNone() || source.optUnwrap().kind != kind) break shared;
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
                    EvalOutcome.ofValue(new ValueDynamic(
                            sourced.optUnwrap().source(), new TypeCompositeDynamic(kind, IOrderedMap.from(retyped))))));
        }
        var sourceParts =
                switch (kind) {
                    case RECORD ->
                        GenAspectRecord.getMaybe(xx, sourceType).optUnwrap().aspectRecordTakeFields(xx, loc, value);
                    case TUPLE ->
                        indexed(GenAspectTuple.getMaybe(xx, sourceType)
                                .optUnwrap()
                                .aspectTupleTakeElements(xx, loc, value));
                };
        var erb = new Erb(loc);
        var converted = new TOrderedMap<ConstKey, CompositeField>();
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : fields) {
            var key = entry.getKey();
            var part = sourceParts.getOpt(key);
            if (part.optIsNone()) {
                return EResult.err(loc, "missing field '" + key.constKeyToCanonical() + "' for " + typeDesc());
            }
            var partCv = erb.mustEr(part.optUnwrap());
            if (partCv.optIsNone()) continue;
            switch (entry.getValue()) {
                case CompositeField.Slot slot -> {
                    var conv = erb.mustErCv(Eval.typecheckConvert(xx, loc, slot.type(), partCv.optUnwrap()));
                    if (conv.optIsNone()) continue;
                    parts.put(key, EResult.ok(conv.optUnwrap()));
                    converted.put(key, slot);
                }
                case CompositeField.Held held -> {
                    var conv = erb.mustErCv(Eval.typecheckConvert(xx, loc, fieldType(held), partCv.optUnwrap()));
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
                        new TypeCompositeDynamic(kind, IOrderedMap.from(converted)), IOrderedMap.from(parts)))));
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
        for (var entry : parts.entrySet()) {
            var partRes = entry.getValue();
            if (partRes.hasErrors()) return partRes.reerr();
            var partCv = partRes.requireValue("TypeCompositeDynamic::typeCastTo part");
            var partCast = partCv.value().optUnwrap().valueType().typeCastTo(xx, loc, partCv, destType);
            if (partCast.hasErrors()) return partCast.reerr();
            var partReg = DynUtil.materialize(xx, loc, partCast.requireValue("TypeCompositeDynamic::typeCastTo cast"));
            if (partReg.hasErrors()) return partReg.reerr();
            switch (kind) {
                case RECORD -> {
                    switch (entry.getKey()) {
                        case ConstKey.Str s -> elems.add(b.constString(s.value()));
                        case ConstKey.Uint u -> {
                            return EResult.err(loc, "record type built at runtime needs string keys, got " + u.value());
                        }
                    }
                }
                case TUPLE -> {}
            }
            elems.add(b.reg(partReg.requireValue("TypeCompositeDynamic::typeCastTo reg")));
        }
        var array = b.newObjectArray(elems);
        var out =
                switch (kind) {
                    case RECORD -> b.invokeStatic(GenCodegenDescriptors.RECORD_NEW_DYNAMIC, array);
                    case TUPLE -> b.invokeStatic(GenCodegenDescriptors.TUPLE_NEW_DYNAMIC, array);
                };
        return EResult.ok(DynUtil.regToValue(b.code(), out, destType));
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.COMPOSITE_DYNAMIC);
    }
}
