package compilerxyz.main.eval.value.tuple;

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
import compilerxyz.main.eval.value.AspectConstDynamicOf;
import compilerxyz.main.eval.value.composite.CompositeField;
import compilerxyz.main.eval.value.composite.CompositeKind;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.eval.value.hosted.TypeHostedConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.gen.AspectTuple;
import compilerxyz.main.gen.AspectType;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectElementUseConst;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectTuple;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactTupleDataCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6147L)
public record Tuple(IList<TupleElement> elements, ArtifactSupport.ArtifactIdHolder artifactIdCell)
        implements Aspect, Type, Value {

    public Tuple(IList<TupleElement> elements) {
        this(elements, new ArtifactSupport.ArtifactIdHolder());
    }

    public EResult<CodeValue> accessOrIndex(ExprContext xx, QExprId loc, CodeValue selfCv, Opt<Integer> accessIndex) {
        var selfValue = selfCv.value();
        if (selfValue.optIsNone()) {
            throw new IllegalStateException("Tuple::accessOrIndex: CodeValue has no value");
        }
        return switch (selfValue.optUnwrap()) {
            case Tuple tuple -> {
                var b = new JavaBytecodeBuilder(loc);
                EvalOutcome accessedOutcome = null;
                var held = new TList<CodeValue>();
                for (int i = 0; i < tuple.elements().size(); i++) {
                    boolean isAccessed = accessIndex.optIsSome() && accessIndex.optUnwrap() == i;
                    var e = tuple.elements().get(i);
                    TupleElement.EvalRes er;
                    switch (e) {
                        case TupleElement.EvalRes r -> er = r;
                        case TupleElement.Dynamic d ->
                            throw new IllegalStateException("Tuple::accessOrIndexSourceless: element " + i
                                    + " is not EvalRes; sourceless value tuple cannot carry a"
                                    + " TupleElement.Dynamic entry");
                    }
                    var res = er.result();
                    if (res.hasErrors()) {
                        if (isAccessed) yield EResult.err(loc, "Tuple element " + i + " evaluated to error");
                        continue;
                    }
                    var cv = res.valueOpt();
                    if (!res.hasErrors()
                            && cv.optIsSome()
                            && cv.optUnwrap().value().optIsNone()) {
                        yield EResult.err(
                                loc,
                                "Tuple element " + i
                                        + " yields no value (a statement, a block falling through without a return, or"
                                        + " one never falling through: throw/panic); this expression is not valid in a"
                                        + " tuple element position");
                    }
                    var elemCv = res.requireValue("Tuple::accessOrIndexSourceless element");
                    var elemSome = (Opt.Some<Value>) elemCv.value();
                    Type elemType = elemSome.value().valueType();
                    if (isAccessed) {
                        var useCv = elemCv;
                        var useConstOpt = GenAspectElementUseConst.getMaybe(xx, elemType);
                        if (useConstOpt.optIsSome()) {
                            var useRes = useConstOpt.optUnwrap().aspectElementUseConstElementUseConst(xx, loc, elemCv);
                            if (useRes.hasErrors()) yield useRes.reerr();
                            useCv = useRes.requireValue("Tuple::accessOrIndexSourceless useConst");
                        }
                        var useAdd = b.addCode(loc, useCv.code());
                        if (useAdd.optIsSome()) yield EResult.errs(useAdd.optUnwrap());
                        accessedOutcome = useCv.outcome();
                        continue;
                    }
                    var elemAdd = b.addCode(loc, elemCv.code());
                    if (elemAdd.optIsSome()) yield EResult.errs(elemAdd.optUnwrap());
                    held.add(elemCv);
                }
                for (int hi = held.size() - 1; hi >= 0; hi--) {
                    var heldCv = held.get(hi);
                    var fullDropOpt = GenAspectDropDynamic.getMaybe(
                            xx, heldCv.value().optUnwrap().valueType());
                    if (fullDropOpt.optIsSome()) {
                        var dropRes = fullDropOpt.optUnwrap().aspectDropDynamicDrop(xx, loc, heldCv);
                        if (dropRes.hasErrors()) yield dropRes.reerr();
                        var dropAdd = b.addCode(loc, dropRes.requireValue("Tuple::accessOrIndexSourceless drop"));
                        if (dropAdd.optIsSome()) yield EResult.errs(dropAdd.optUnwrap());
                    }
                }
                if (accessIndex.optIsSome()) {
                    if (accessedOutcome == null) {
                        yield EResult.err(loc, "Tuple element " + accessIndex.optUnwrap() + " not found");
                    }
                    if (b.isEmpty()) yield EResult.ok(new CodeValue(Code.none(loc), accessedOutcome));
                    yield EResult.ok(new CodeValue(Code.target(b.code()), accessedOutcome));
                }
                if (b.isEmpty()) yield EResult.ok(new CodeValue(Code.none(loc), EvalOutcome.NO_VALUE));
                yield EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
            }
            default ->
                throw new IllegalStateException("Tuple::accessOrIndex: expected a tuple value, got "
                        + selfValue.optUnwrap().getClass());
        };
    }

    public static Object compositeOf(ExprContext xx, Tuple declared, Tuple value) {
        var slotTypes = new TList<Type>();
        var slotIndices = new TList<Integer>();
        for (int i = 0; i < declared.elements().size(); i++) {
            switch (declared.elements().get(i)) {
                case TupleElement.Dynamic d -> {
                    slotTypes.add(d.type());
                    slotIndices.add(i);
                }
                case TupleElement.EvalRes held -> {}
            }
        }
        var keyed = new TOrderedMap<ConstKey, Type>();
        for (int j = 0; j < slotTypes.size(); j++) keyed.put(new ConstKey.Uint(slotIndices.get(j)), slotTypes.get(j));
        var slotInfo = TypeCompositeDynamic.slotSort(xx, CompositeKind.TUPLE, keyed);
        var args = new Object[slotTypes.size()];
        for (int j = 0; j < slotTypes.size(); j++) {
            var index = slotIndices.get(j);
            var elementValue =
                    switch (value.elements().get(index)) {
                        case TupleElement.EvalRes held ->
                            held.result()
                                    .requireValue("Tuple::compositeOf element result")
                                    .value()
                                    .optUnwrap();
                        case TupleElement.Dynamic d ->
                            throw new IllegalStateException(
                                    "Tuple::compositeOf: imported tuple element " + index + " has no value");
                    };
            args[slotInfo.slotOfKey().getOpt(new ConstKey.Uint(index)).optUnwrap()] =
                    Record.hostOf(xx, slotTypes.get(j), elementValue);
        }
        return CompositeClassEmitter.construct(xx, slotInfo.sortedTypes(), args);
    }

    public static final ExporterRootDelegate DATA_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "tuple data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactTupleData body;
            try {
                body = ArtifactTupleDataCodec.fromValue(data);
            } catch (RuntimeException e) {
                return EResult.err(loc, "tuple data: failed to parse ArtifactTupleData: " + e.getMessage());
            }
            var erb = new Erb(loc);
            var declared = erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, body.type()));
            var value = erb.mustErMaybeUnreachable(ArtifactSupport.importArtifact(xx, loc, body.value()));
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            return EResult.ok(compositeOf(
                    xx,
                    MustCast.mustCast(Tuple.class, declared.optUnwrap()),
                    MustCast.mustCast(Tuple.class, value.optUnwrap())));
        }
    };

    @Override
    public String typeDesc() {
        var parts = new TList<String>(elements.size());
        for (var e : elements) {
            parts.add(
                    switch (e) {
                        case TupleElement.Dynamic d -> d.type().typeDesc();
                        case TupleElement.EvalRes r ->
                            tupleElementType(r).optMap(Type::typeDesc).optUnwrapOr("?");
                    });
        }
        return "tuple(" + String.join(", ", parts) + ")";
    }

    public Type valueType() {
        for (var e : elements) {
            switch (e) {
                case TupleElement.Dynamic d -> {}
                case TupleElement.EvalRes r -> {
                    var elemOpt = r.result().valueOpt();
                    if (elemOpt.optIsNone() || elemOpt.optUnwrap().value().optIsNone()) {
                        throw new IllegalStateException("Tuple::valueType: element has no value");
                    }
                }
            }
        }
        return this;
    }

    public TypeCompositeDynamic dynamicForm(ExprContext xx) {
        var out = new TOrderedMap<ConstKey, CompositeField>();
        for (int i = 0; i < elements.size(); i++) {
            out.put(
                    new ConstKey.Uint(i),
                    switch (elements.get(i)) {
                        case TupleElement.Dynamic d -> new CompositeField.Slot(TypeHostedConst.of(xx, d.type()));
                        case TupleElement.EvalRes er -> new CompositeField.Held(er.result());
                    });
        }
        return new TypeCompositeDynamic(CompositeKind.TUPLE, IOrderedMap.from(out));
    }

    @CodegenDescriptor
    public static Tuple newDynamic(Object[] elems) {
        var out = new TList<TupleElement>(elems.length);
        for (var raw : elems) {
            var t = MustCast.mustCast(Type.class, raw);
            out.add(new TupleElement.Dynamic(t));
        }
        return new Tuple(IList.from(out));
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenTrivialIdentityAspects.TUPLE_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectTuple.AspectId)) {
            return Opt.some(new AspectTupleTuple(this));
        }
        if (key.equals(GenAspectType.AspectId)) {
            var elementAspects = new TList<AspectType>(elements.size());
            for (var element : elements) {
                var elementType = tupleElementType(element);
                if (elementType.optIsNone()) return Opt.none();
                var elementAspect = GenAspectType.getMaybe(xx, elementType.optUnwrap());
                if (elementAspect.optIsNone()) return Opt.none();
                elementAspects.add(elementAspect.optUnwrap());
            }
            return Opt.some(new AspectTypeTuple(IList.from(elementAspects)));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldTuple(this));
        }
        if (key.equals(GenAspectDropDynamic.AspectId)) {
            return Opt.some(new AspectDropDynamicTuple(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindTuple(this));
        }
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicOf(dynamicForm(xx)));
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return GenAspectInitialBind.getMaybe(xx, dynamicForm(xx)).optMap(a -> a);
        }
        return Opt.none();
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_IDENTITY).optIsNone()) return false;
        for (var element : elements) {
            var elementType = tupleElementType(element);
            if (elementType.optIsNone()) return false;
            if (!elementType.optUnwrap().typeCanCastTo(xx, loc, destType)) return false;
        }
        return true;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "Tuple::typeCastTo: CodeValue has no value");
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var elementResults = new TList<EResult<CodeValue>>();
        switch (cv.value().optUnwrap()) {
            case Tuple tuple -> {
                for (var element : tuple.elements()) {
                    switch (element) {
                        case TupleElement.EvalRes er -> elementResults.add(er.result());
                        case TupleElement.Dynamic d ->
                            throw new IllegalStateException("Tuple::typeCastTo: tuple value has a Dynamic element");
                    }
                }
            }
            default ->
                throw new IllegalStateException("Tuple::typeCastTo: expected a tuple value, got "
                        + cv.value().optUnwrap().getClass());
        }
        var elems = new TList<JavaBytecodeReg>(elementResults.size());
        for (var elemRes : elementResults) {
            if (elemRes.hasErrors()) return elemRes.reerr();
            var elemCv = elemRes.requireValue("Tuple::typeCastTo element");
            if (elemCv.value().optIsNone()) {
                return EResult.err(loc, "Tuple::typeCastTo: element has no value");
            }
            var elementCast = elemCv.value().optUnwrap().valueType().typeCastTo(xx, loc, elemCv, destType);
            if (elementCast.hasErrors()) return elementCast.reerr();
            var elementReg = DynUtil.materialize(xx, loc, elementCast.requireValue("Tuple::typeCastTo element cast"));
            if (elementReg.hasErrors()) return elementReg.reerr();
            elems.add(b.reg(elementReg.requireValue("Tuple::typeCastTo element reg")));
        }
        var array = b.newObjectArray(elems);
        var out = b.invokeStatic(GenCodegenDescriptors.TUPLE_NEW_DYNAMIC, array);
        return EResult.ok(DynUtil.regToValue(b.code(), out, destType));
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(xx, other, GenTrivialIdentityAspects.TUPLE_IDENTITY, Tuple.class);
        if (oOpt.optIsNone()) return false;
        var o = oOpt.optUnwrap();
        if (elements.size() != o.elements().size()) return false;
        for (int i = 0; i < elements.size(); i++) {
            var aType = tupleElementType(elements.get(i));
            var bType = tupleElementType(o.elements().get(i));
            if (aType.optIsNone() || bType.optIsNone()) return false;
            if (!aType.optUnwrap().typeIsEqual(xx, bType.optUnwrap())) return false;
        }
        return true;
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        var sourceTuple = GenAspectTuple.getMaybe(xx, sourceType);
        if (!sourceTuple.optIsSome()) {
            return false;
        }
        return ((Opt.Some<AspectTuple>) sourceTuple)
                        .value()
                        .aspectTupleElementTypes()
                        .size()
                == elements.size();
    }

    static Opt<Type> tupleElementType(TupleElement e) {
        return switch (e) {
            case TupleElement.Dynamic d -> Opt.some(d.type());
            case TupleElement.EvalRes er -> {
                if (er.result().hasErrors()) yield Opt.none();
                var cvOpt = er.result().valueOpt();
                if (cvOpt.optIsNone() || cvOpt.optUnwrap().value().optIsNone()) yield Opt.none();
                yield Opt.some(cvOpt.optUnwrap().value().optUnwrap().valueType());
            }
        };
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
        var srcElements = GenAspectTuple.getMaybe(xx, srcType).optUnwrap().aspectTupleTakeElements(xx, loc, srcValue);
        var erb = new Erb(loc);
        var converted = new TList<EResult<CodeValue>>(elements.size());
        for (int i = 0; i < elements.size(); i++) {
            var srcElement = srcElements.get(i);
            if (srcElement.hasErrors()) {
                converted.add(srcElement);
                continue;
            }
            var destType = tupleElementType(elements.get(i));
            if (destType.optIsNone()) return EResult.err(loc, "Tuple::typeCastFrom: dest element " + i + " missing");
            var convOpt = erb.mustErCv(Eval.typecheckConvert(
                    xx, loc, destType.optUnwrap(), srcElement.requireValue("Tuple::typeCastFrom source element")));
            if (convOpt.optIsNone()) continue;
            converted.add(EResult.ok(convOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(xx.target.targetTuple(xx, loc, cv.code(), converted));
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var tuple = MustCast.mustCast(Tuple.class, self);
            var cell = tuple.artifactIdCell();
            return ArtifactSupport.implExportIndependentArtifact(xx, cell, () -> {
                var erb = new Erb(loc);
                var elementArtifacts = new TList<Artifact>(tuple.elements().size());
                for (var e : tuple.elements()) {
                    Type elemType;
                    switch (e) {
                        case TupleElement.Dynamic d -> elemType = d.type();
                        case TupleElement.EvalRes r -> {
                            var cvOpt = erb.mustErMaybeUnreachable(r.result());
                            if (cvOpt.optIsNone()) continue;
                            var cv = cvOpt.optUnwrap();
                            if (cv.value().optIsNone()) {
                                erb.errPush("Tuple element has no value to serialize");
                                continue;
                            }
                            elemType = cv.value().optUnwrap().valueType();
                        }
                    }
                    var artOpt = erb.mustErMaybeUnreachable(Exporters.exportType(xx, loc, elemType));
                    if (artOpt.optIsSome()) elementArtifacts.add(artOpt.optUnwrap());
                }
                if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
                var data = new TOrderedMap<String, JsonValue>();
                data.put("elements", ArtifactJson.encodeArtifactList(elementArtifacts));
                return EResult.ok(makeBody.apply(new JsonValueObject(data)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "Tuple requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            var elementArtifactsHolder = new TList<TList<Artifact>>();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        JsonValueObject obj;
                        switch (raw) {
                            case JsonValueObject o -> obj = o;
                            case JsonValueNull n -> {
                                return new Result.Err<>("Tuple data: expected object");
                            }
                            case JsonValueBoolean b -> {
                                return new Result.Err<>("Tuple data: expected object");
                            }
                            case JsonValueNumber n -> {
                                return new Result.Err<>("Tuple data: expected object");
                            }
                            case JsonValueString s -> {
                                return new Result.Err<>("Tuple data: expected object");
                            }
                            case JsonValueArray a -> {
                                return new Result.Err<>("Tuple data: expected object");
                            }
                        }
                        var elementsJsonOpt = obj.get("elements");
                        if (elementsJsonOpt.optIsNone()) {
                            return new Result.Err<>("Tuple data: missing 'elements'");
                        }
                        var elementsJson = elementsJsonOpt.optUnwrap();
                        TList<Artifact> decoded;
                        try {
                            decoded = ArtifactJson.decodeArtifactList(elementsJson);
                        } catch (RuntimeException e) {
                            return new Result.Err<>("Tuple data: malformed elements: " + e.getMessage());
                        }
                        return new Result.Ok<>(decoded);
                    },
                    (elementArts) -> {
                        elementArtifactsHolder.add(elementArts);
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var slots = new TList<TupleElement>(elementArts.size());
                            for (var ea : elementArts) {
                                var t = ArtifactSupport.independentFinalizeImportTypeArtifact(xx2, loc2, ea);
                                if (t.hasErrors()) {
                                    throw new IllegalStateException("Failed to deserialize tuple element type");
                                }
                                slots.add(new TupleElement.Dynamic(t.requireValue("Tuple::finalizer element type")));
                            }
                            var out = new Tuple(IList.from(slots));
                            out.artifactIdCell().set(idValue);
                            return out;
                        };
                        return new Result.Ok<>(
                                new ArtifactSupport.ImportIndependentResult(Opt.none(), elementArts, fin));
                    });
        }
    };

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.TUPLE);
    }

    @Override
    public Opt<ArtifactExporter> valueArtifactExporter(ExprContext xx) {
        return typeArtifactExporter(xx);
    }
}
