package compilerxyz.main.eval.value.list;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.AspectReferenceDynamicObject;
import compilerxyz.main.eval.aspect.AspectSetDynamicDefault;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeInsnBody;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaConstArray;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.array.TypeArrayConst;
import compilerxyz.main.eval.value.array.TypeArrayDynamic;
import compilerxyz.main.eval.value.cursor.TypeCursorDynamic;
import compilerxyz.main.eval.value.cursor.TypeIterDynamic;
import compilerxyz.main.gen.AspectLift;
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
import compilerxyz.main.gen.GenAspectReference;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenAspectStringDynamic;
import compilerxyz.main.gen.GenListStoreKind;
import compilerxyz.main.gen.GenLists;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactListTypeCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.ListStore;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.function.Function;
import org.objectweb.asm.Opcodes;

@BuiltinLight(uniqueId = 6499L)
public final class TypeListDynamic<T extends Type> implements Aspect, Type {

    public final T elementType;
    private final GenListStoreKind storeKind;
    public final JavaInternalName storeName;
    public final Unique identity;
    public final boolean boxedStore;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public TypeListDynamic(
            T elementType,
            JavaInternalName storeName,
            Unique identity,
            boolean boxedStore,
            GenListStoreKind storeKind) {
        this.elementType = elementType;
        this.storeName = storeName;
        this.identity = identity;
        this.boxedStore = boxedStore;
        this.storeKind = storeKind;
    }

    public static <T extends Type> TypeListDynamic<T> ofObject(T elementType) {
        return new TypeListDynamic<>(
                elementType,
                JavaInternalName.fromClass(TList.class),
                GenTrivialIdentityAspects.TYPE_LIST_DYNAMIC_IDENTITY,
                true,
                GenListStoreKind.OBJECT);
    }

    public JavaDataDescriptor elementDescriptor(ExprContext xx) {
        return GenAspectDynamic.getMaybe(xx, TypeForms.registerForm(xx, elementType))
                .optUnwrap()
                .aspectDynamicJvmClass(xx);
    }

    public JavaDataDescriptor slotDescriptor(ExprContext xx) {
        return boxedStore ? JvmConstants.DESC_OBJECT : elementDescriptor(xx);
    }

    public JavaBytecodeReg elementDecode(ExprContext xx, JavaBytecodeBuilder b, JavaBytecodeReg raw) {
        if (!boxedStore) return raw;
        return b.checkcastNarrow(elementDescriptor(xx), raw);
    }

    public JavaMethodDescriptor addDescriptor(ExprContext xx) {
        return JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_VOID, TList.of(slotDescriptor(xx)));
    }

    public JavaMethodDescriptor getDescriptor(ExprContext xx) {
        return JavaMethodDescriptor.fromParts(slotDescriptor(xx), TList.of(JavaDataDescriptor.DESC_INT));
    }

    public static final JavaMethodDescriptor SIZE_DESCRIPTOR =
            JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_INT, TList.of());

    public ListStore newStore() {
        return storeKind.newStore();
    }

    public ListStore newStoreOfArray(Object values) {
        return storeKind.newStoreOfArray(values);
    }

    public Object storeToArray(ListStore store) {
        return storeKind.storeToArray(store);
    }

    public JavaDataDescriptor storeDescriptor() {
        return JavaDataDescriptor.fromInternalName(storeName);
    }

    public EResult<CodeDynamicReg> emitNew(ExprContext xx, QExprId loc, TList<CodeValue> elements) {
        var addDesc = addDescriptor(xx);
        var b = new JavaBytecodeBuilder(loc);
        boolean allConstant = true;
        var constants = new TList<Object>(elements.size());
        for (var element : elements) {
            var sourceOpt = DynUtil.sourceOf(xx, element.value().optUnwrap());
            Opt<Object> constant = switch (sourceOpt) {
                case Opt.None<ValueDynamicSource> opt -> Opt.none();
                case Opt.Some<ValueDynamicSource> opt ->
                    switch (opt.value()) {
                        case ValueDynamicSource.Constant valueDynamicSource -> Opt.some(valueDynamicSource.value());
                        case ValueDynamicSource.Reg valueDynamicSource -> Opt.none();
                        case ValueDynamicSource.Slot valueDynamicSource -> Opt.none();
                        case ValueDynamicSource.Field valueDynamicSource -> Opt.none();
                    };
            };
            if (constant.optIsNone()) {
                allConstant = false;
                break;
            }
            constants.add(constant.optUnwrap());
        }
        if (allConstant && elementsEncodable(xx)) {
            for (var element : elements) {
                var carryRes = b.addCode(loc, element.code());
                if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
            }
            return EResult.ok(b.code(emitNewConst(xx, b, constants)));
        }
        var regs = new TList<JavaBytecodeReg>(elements.size());
        var erb = new Erb(loc);
        for (var element : elements) {
            var regOpt = erb.mustEr(DynUtil.valueReg(xx, loc, element));
            if (regOpt.optIsSome()) regs.add(b.reg(regOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        var list = b.newInstance(storeName, JavaMethodDescriptor.fromConstructorParts(TList.of()));
        for (var reg : regs) b.invokeVirtualVoid(storeName, "add", addDesc, list, reg);
        return EResult.ok(b.code(list));
    }

    public boolean elementsEncodable(ExprContext xx) {
        var element = elementDescriptor(xx);
        if (element.equals(JvmConstants.DESC_STRING)) return true;
        return switch (element.value()) {
            case "Z", "B", "S", "I", "J", "F", "D" -> true;
            default -> false;
        };
    }

    public JavaBytecodeReg emitNewConst(ExprContext xx, JavaBytecodeBuilder b, TList<Object> values) {
        var elementDesc = elementDescriptor(xx);
        var encoder = Base64.getEncoder();
        int n = values.size();
        String encoded;
        if (elementDesc.equals(JvmConstants.DESC_STRING)) {
            var lengths = ByteBuffer.allocate(n * Integer.BYTES);
            var text = new StringBuilder();
            for (var v : values) {
                var str = MustCast.mustCast(String.class, v);
                lengths.putInt(str.length());
                text.append(str);
            }
            encoded = encoder.encodeToString(lengths.array()) + JavaConstArray.STRING_SEPARATOR + text;
        } else {
            var buf = ByteBuffer.allocate(n * elementDesc.packedWidth());
            for (var v : values) {
                switch (elementDesc.value()) {
                    case "Z" -> buf.put((byte) (MustCast.mustCast(Boolean.class, v) ? 1 : 0));
                    case "B" -> buf.put(MustCast.mustCast(Number.class, v).byteValue());
                    case "S" -> buf.putShort(MustCast.mustCast(Number.class, v).shortValue());
                    case "I" -> buf.putInt(MustCast.mustCast(Number.class, v).intValue());
                    case "J" -> buf.putLong(MustCast.mustCast(Number.class, v).longValue());
                    case "F" -> buf.putFloat(MustCast.mustCast(Number.class, v).floatValue());
                    case "D" -> buf.putDouble(MustCast.mustCast(Number.class, v).doubleValue());
                    default -> throw new IllegalStateException("no constant array encoding for " + elementDesc);
                }
            }
            encoded = encoder.encodeToString(buf.array());
        }
        var array = b.constArray(elementDesc, encoded);
        if (boxedStore) {
            return b.invokeStatic(
                    storeName,
                    "of",
                    JavaMethodDescriptor.fromParts(storeDescriptor(), TList.of(JvmConstants.DESC_OBJECT.arrayOf())),
                    array);
        }
        return b.invokeStatic(
                storeName,
                "ofArray",
                JavaMethodDescriptor.fromParts(storeDescriptor(), TList.of(array.desc)),
                b.arrayClone(array));
    }

    TMap<ConstKey, Type> methodTypes(ExprContext xx) {
        var m = new TMap<ConstKey, Type>();
        m.put(new ConstKey.Str("push"), new TypeListPushDynamic(this));
        m.put(GET_KEY, new TypeListGetDynamic(this));
        m.put(new ConstKey.Str("set"), new TypeListSetDynamic(this));
        m.put(ITER_KEY, new TypeIterDynamic(new TypeCursorDynamic(new TypeCursorDynamic.Kind.OfList(this))));
        if (GenAspectStringDynamic.getMaybe(xx, elementType).optIsSome()) {
            m.put(new ConstKey.Str("join"), new TypeListJoinDynamic(elementType));
        }
        return m;
    }

    static final ConstKey GET_KEY = new ConstKey.Str("get");

    static final ConstKey ITER_KEY = new ConstKey.Str("iter");

    static final ConstKey LEN_KEY = new ConstKey.Str("len");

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
        return "list(" + elementType.typeDesc() + ")";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return switch (GenAspectLift.getMaybe(xx, TypeForms.registerForm(xx, elementType))) {
                case Opt.Some<AspectLift> opt -> Opt.some(new AspectLiftListDynamic<>(this));
                case Opt.None<AspectLift> opt -> Opt.none();
            };
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindListDynamic<>(this));
        }
        if (key.equals(identity)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectDropDynamic.AspectId)) {
            return GenAspectDropDynamic.getMaybe(xx, elementType).optIsSome()
                    ? Opt.some(new AspectDropDynamicListDynamic<>(this))
                    : Opt.none();
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldListDynamic<>(this));
        }
        if (key.equals(GenAspectReference.AspectId)) {
            return Opt.some(new AspectReferenceDynamicObject(this));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(new AspectConsumeDynamicListDynamic<>(this));
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicListDynamic<>(this));
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(AspectSetDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(new AspectBindDynamicListDynamic<>(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(new AspectBindListDynamic<>(this));
        }
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstListDynamic<>(this));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicListDynamic<>(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        return Opt.none();
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(xx, other, identity, TypeListDynamic.class);
        return oOpt.optIsSome() && elementType.typeIsEqual(xx, oOpt.optUnwrap().elementType);
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        if (typeIsEqual(xx, sourceType)) return true;
        var elementTypesOpt = Eval.recordElementTypes(xx, sourceType);
        if (elementTypesOpt.optIsSome()) {
            for (var sourceElement : elementTypesOpt.optUnwrap()) {
                if (!canConvert(xx, loc, sourceElement, elementType)) return false;
            }
            return true;
        }
        var arrayElement = arrayElementType(xx, sourceType);
        return arrayElement.optIsSome() && canConvert(xx, loc, arrayElement.optUnwrap(), elementType);
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsSome() && typeIsEqual(xx, cv.value().optUnwrap().valueType())) {
            return EResult.ok(cv);
        }
        var addDesc = addDescriptor(xx);
        if (cv.value().optIsNone()) {
            return EResult.err(loc, typeDesc() + "::typeCastFrom: CodeValue has no value");
        }
        var value = cv.value().optUnwrap();
        var sourceType = value.valueType();
        var storeCtor = JavaMethodDescriptor.fromConstructorParts(TList.of());
        if (Eval.recordElementTypes(xx, sourceType).optIsSome()) {
            var erb = new Erb(loc);
            var elementsOpt = erb.mustEr(Eval.recordElements(xx, loc, value, typeDesc() + " from a tuple"));
            if (elementsOpt.optIsNone()) return erb.failed();
            var elements = new TList<CodeValue>();
            for (var elementRes : elementsOpt.optUnwrap()) {
                var elementOpt = erb.mustEr(elementRes);
                if (elementOpt.optIsNone()) continue;
                var dynOpt = erb.mustEr(DynUtil.materializeValue(xx, loc, elementType, elementOpt.optUnwrap()));
                if (dynOpt.optIsSome()) elements.add(dynOpt.optUnwrap());
            }
            var madeOpt = erb.mustEr(emitNew(xx, loc, elements));
            if (madeOpt.optIsNone()) return erb.failed();
            var b = new JavaBytecodeBuilder(loc);
            var carryRes = b.addCode(loc, cv.code());
            if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
            return EResult.ok(DynUtil.regToValue(xx, b.code(), b.reg(madeOpt.optUnwrap()), this));
        }
        var sourceElementType = arrayElementType(xx, sourceType).optUnwrap();
        if (elementsDrop(xx)) return elementsMoveRefused(loc, sourceType, this);
        var sourceElementDesc = JvmSort.descriptor(xx, sourceElementType);
        var arrayDesc = sourceElementDesc.arrayOf();
        var storeDesc = storeDescriptor();
        CodeDynamicReg base;
        switch (DynUtil.materialize(xx, loc, TypeForms.dynamicForm(xx, sourceType), cv)) {
            case EResult.Ok<CodeDynamicReg> result -> base = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var baseSlot = new BindingId();
        var indexSlot = new BindingId();
        var listSlot = new BindingId();
        var loopKey = new JumpKey();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.store(baseSlot, b.reg(base));
        b.store(indexSlot, b.constInt(0));
        b.store(listSlot, b.newInstance(storeName, storeCtor));
        b.land(loopKey);
        var index = b.load(indexSlot, JavaDataDescriptor.DESC_INT);
        var size = b.op(Opcodes.ARRAYLENGTH, JavaDataDescriptor.DESC_INT, b.load(baseSlot, arrayDesc));
        b.branch(Opcodes.IF_ICMPGE, doneKey, index, size);
        var eb = new JavaBytecodeBuilder(loc);
        var sourceElement = eb.op(
                sourceElementDesc.arrayLoadOpcode(),
                sourceElementDesc,
                eb.load(baseSlot, arrayDesc),
                eb.load(indexSlot, JavaDataDescriptor.DESC_INT));
        CodeDynamicReg element;
        switch (DynUtil.materialize(
                xx, loc, elementType, DynUtil.regToValue(xx, eb.code(), sourceElement, sourceElementType))) {
            case EResult.Ok<CodeDynamicReg> result -> element = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var list = b.load(listSlot, storeDesc);
        b.invokeVirtualVoid(storeName, "add", addDesc, list, b.reg(element));
        b.store(
                indexSlot,
                b.op(
                        Opcodes.IADD,
                        JavaDataDescriptor.DESC_INT,
                        b.load(indexSlot, JavaDataDescriptor.DESC_INT),
                        b.constInt(1)));
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), b.load(listSlot, storeDesc), this));
    }

    static boolean canConvert(ExprContext xx, QExprId loc, Type source, Type dest) {
        return source.typeCanCastTo(xx, loc, dest) || dest.typeCanCastFrom(xx, loc, source);
    }

    private static Opt<Type> arrayElementType(ExprContext xx, Type sourceType) {
        var dynamicOpt = AspectLookup.getMaybe(
                xx, sourceType, GenTrivialIdentityAspects.TYPE_ARRAY_DYNAMIC_IDENTITY, TypeArrayDynamic.class);
        if (dynamicOpt.optIsSome()) return Opt.some(dynamicOpt.optUnwrap().elementType);
        var constOpt = AspectLookup.getMaybe(
                xx, sourceType, GenTrivialIdentityAspects.TYPE_ARRAY_CONST_IDENTITY, TypeArrayConst.class);
        if (constOpt.optIsSome()) return Opt.some(TypeForms.dynamicForm(xx, constOpt.optUnwrap().elementType));
        return Opt.none();
    }

    private static Opt<TypeArrayDynamic> destArray(ExprContext xx, Type destType) {
        return AspectLookup.getMaybe(
                xx, destType, GenTrivialIdentityAspects.TYPE_ARRAY_DYNAMIC_IDENTITY, TypeArrayDynamic.class);
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        var arrayOpt = destArray(xx, destType);
        return arrayOpt.optIsSome() && canConvert(xx, loc, elementType, arrayOpt.optUnwrap().elementType);
    }

    private boolean elementsDrop(ExprContext xx) {
        return GenAspectDropDynamic.getMaybe(xx, elementType).optIsSome();
    }

    private EResult<CodeValue> elementsMoveRefused(QExprId loc, Type sourceType, Type destType) {
        return EResult.err(
                loc,
                sourceType.typeDesc() + " as " + destType.typeDesc() + ": the elements (" + elementType.typeDesc()
                        + ") drop; this target cannot move a container's elements and copying them would drop each twice");
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        var array = destArray(xx, destType).optUnwrap();
        if (elementsDrop(xx)) return elementsMoveRefused(loc, this, destType);
        var destElementType = array.elementType;
        var destElementDesc = JvmSort.descriptor(xx, destElementType);
        var arrayDesc = array.descriptor(xx);
        var storeDesc = storeDescriptor();
        CodeDynamicReg base;
        switch (DynUtil.materialize(xx, loc, cv)) {
            case EResult.Ok<CodeDynamicReg> result -> base = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var listSlot = new BindingId();
        var sizeSlot = new BindingId();
        var arraySlot = new BindingId();
        var indexSlot = new BindingId();
        var loopKey = new JumpKey();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.store(listSlot, b.reg(base));
        b.store(sizeSlot, b.invokeVirtual(storeName, "size", SIZE_DESCRIPTOR, b.load(listSlot, storeDesc)));
        b.store(
                arraySlot,
                b.insn(
                        new JavaBytecodeInsnBody.ArrayAlloc(destElementDesc),
                        arrayDesc,
                        b.load(sizeSlot, JavaDataDescriptor.DESC_INT)));
        b.store(indexSlot, b.constInt(0));
        b.land(loopKey);
        b.branch(
                Opcodes.IF_ICMPGE,
                doneKey,
                b.load(indexSlot, JavaDataDescriptor.DESC_INT),
                b.load(sizeSlot, JavaDataDescriptor.DESC_INT));
        var eb = new JavaBytecodeBuilder(loc);
        var raw = eb.invokeVirtual(
                storeName,
                "get",
                getDescriptor(xx),
                eb.load(listSlot, storeDesc),
                eb.load(indexSlot, JavaDataDescriptor.DESC_INT));
        var sourceElement = elementDecode(xx, eb, raw);
        CodeDynamicReg element;
        switch (DynUtil.materialize(
                xx, loc, destElementType, DynUtil.regToValue(xx, eb.code(), sourceElement, elementType))) {
            case EResult.Ok<CodeDynamicReg> result -> element = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        b.insnVoid(
                new JavaBytecodeInsnBody.Op(destElementDesc.arrayStoreOpcode()),
                b.load(arraySlot, arrayDesc),
                b.load(indexSlot, JavaDataDescriptor.DESC_INT),
                b.reg(element));
        b.store(
                indexSlot,
                b.op(
                        Opcodes.IADD,
                        JavaDataDescriptor.DESC_INT,
                        b.load(indexSlot, JavaDataDescriptor.DESC_INT),
                        b.constInt(1)));
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), b.load(arraySlot, arrayDesc), destType));
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.LIST_DYNAMIC);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var list = MustCast.mustCast(TypeListDynamic.class, self);
            return ArtifactSupport.implExportIndependentArtifact(xx, list.artifactIdCell, () -> {
                Artifact elementArt;
                switch (Exporters.exportType(xx, loc, list.elementType)) {
                    case EResult.Ok<Artifact> result -> elementArt = result.value();
                    case EResult.Failed<Artifact> result -> {
                        return result.failedReerr();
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
                return EResult.err(loc, "TypeListDynamic requires an artifact id to deserialize");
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
                                    "TypeListDynamic data: failed to parse ArtifactListType: " + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var deps = new TList<Artifact>();
                        deps.add(body.elementType());
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var elementT = switch (ArtifactSupport.independentFinalizeImportTypeArtifact(
                                    xx2, loc2, body.elementType())) {
                                case EResult.Ok<Type> result -> result.value();
                                case EResult.Failed<Type> result ->
                                    throw new IllegalStateException(
                                            "TypeListDynamic::finalizer element type: " + result.failedErrors());
                            };
                            var out = GenLists.listDynamic(xx2, elementT);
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
