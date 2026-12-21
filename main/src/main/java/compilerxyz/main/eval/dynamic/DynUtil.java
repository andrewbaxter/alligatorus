package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.BindingSlotDynamic;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.CompileImportContext;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.DefinitionSetClassLoader;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.binding.BindingValue;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.ValueDynamicSourceOrigin;
import compilerxyz.main.eval.value.binding.BindingDynamicBinding;
import compilerxyz.main.eval.value.composite.CompositeSource;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.eval.value.composite.ValueCompositeDynamic;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectBind;
import compilerxyz.main.gen.AspectDynamic;
import compilerxyz.main.gen.AspectDynamicBoxed;
import compilerxyz.main.gen.AspectElementUseDynamic;
import compilerxyz.main.gen.AspectInitialBind;
import compilerxyz.main.gen.AspectRecord;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.function.Function;
import org.objectweb.asm.Opcodes;

public final class DynUtil {
    private DynUtil() {}

    public record ArgSignatureSlot(Type elementType, JavaDataDescriptor jvmDesc) {}

    public static EResult<Binding> initialBind(ExprContext xx, QExprId loc, Type type, BindingId id) {
        return switch (GenAspectInitialBind.get(xx, loc, type)) {
            case EResult.Ok<AspectInitialBind> result ->
                result.value().aspectInitialBindInitialBind(xx, loc, new BindingSlotDynamic(id));
            case EResult.Failed<AspectInitialBind> result -> result.failedReerr();
        };
    }

    public static EResult<TList<ArgSignatureSlot>> argSignatureSlots(ExprContext xx, Type argType) {
        var recordOpt = GenAspectRecord.getMaybe(xx, argType);
        if (recordOpt.optIsSome()) {
            var fieldTypes = recordOpt.optUnwrap().aspectRecordFieldTypes();
            var out = new TList<ArgSignatureSlot>(fieldTypes.size());
            for (var entry : fieldTypes.entrySet()) {
                var et = entry.getValue();
                out.add(new ArgSignatureSlot(et, JvmSort.descriptor(xx, et)));
            }
            return EResult.ok(out);
        }
        return EResult.ok(TList.of(new ArgSignatureSlot(argType, JvmSort.descriptor(xx, argType))));
    }

    public interface ElementDecode {
        JavaBytecodeReg elementDecode(JavaBytecodeBuilder b, JavaBytecodeReg raw);
    }

    public static Opt<JavaBytecodeReg> invokeStaticFunction(
            ExprContext xx,
            QExprId loc,
            JavaBytecodeBuilder b,
            JavaInternalName klass,
            String methodName,
            JavaMethodDescriptor desc,
            boolean needsEvalContext,
            boolean needsCallSite,
            TList<CodeDynamicReg> args) {
        var regs = new TList<JavaBytecodeReg>();
        if (needsEvalContext) {
            regs.add(b.reg(EvalRootEmitter.loadEvalContext(loc, xx)));
        }
        if (needsCallSite) {
            regs.add(b.external(EvalContext.ExternalEntry.of(
                    xx, new BindingId(), GenQExprId.dynamicType(), new External(new ExternalHost.Loc(loc)))));
        }
        for (var arg : args) regs.add(b.reg(arg));
        return b.invoke(Opcodes.INVOKESTATIC, klass, methodName, desc, false, regs);
    }

    public static DefinitionSetClassLoader classLoaderOrCreate(
            CompileImportContext ix, TList<DefinitionSetClassLoader> dependencies) {
        return ix.dynamic.classLoaderOrCreate(dependencies);
    }

    public static EResult<AspectBind.BindResult> bindViaTarget(ExprContext xx, QExprId loc, CodeValue cv) {
        return bindViaTargetAs(
                xx,
                loc,
                cv,
                id -> new BindingDynamicBinding(id, cv.value().optUnwrap().valueType()));
    }

    public static BindResultSlot bindSlot(QExprId loc, BindSubDynamic sub) {
        var key = new BindingId();
        var b = new JavaBytecodeBuilder(loc);
        b.add(sub.value().code());
        b.store(key, sub.value().reg());
        return new BindResultSlot(b.code(), key);
    }

    public static EResult<AspectBind.BindResult> bindViaTargetAs(
            ExprContext xx, QExprId loc, CodeValue cv, Function<BindingId, Binding> slotBinding) {
        var valueOpt = cv.value();
        if (valueOpt.optIsNone()) {
            throw new IllegalStateException("bind_via_target called with absent value in CodeValue");
        }
        var vtype = valueOpt.optUnwrap().valueType();
        if (sourceOf(xx, valueOpt.optUnwrap()).optIsNone()) {
            Binding binding = new BindingValue(valueOpt.optUnwrap());
            return EResult.ok(new AspectBind.BindResult(cv.code(), binding));
        }
        var bindDynOpt = GenAspectBindDynamic.getMaybe(xx, vtype);
        if (bindDynOpt.optIsNone()) {
            return EResult.err(loc, "Type (" + vtype.typeDesc() + ") is missing aspect AspectBindDynamic");
        }
        var erb = new Erb(loc);
        var subResOpt = erb.mustEr(bindDynOpt.optUnwrap().aspectBindDynamicBindDynamic(xx, loc, cv));
        if (subResOpt.optIsNone()) return erb.failed();
        var subOpt = subResOpt.optUnwrap();
        if (subOpt.optIsNone()) {
            return EResult.err(loc, "Type (" + vtype.typeDesc() + ") returned None from AspectBindDynamic");
        }
        var bound = bindSlot(loc, subOpt.optUnwrap());
        Code wrappingCode = Code.target(bound.code);
        return EResult.ok(new AspectBind.BindResult(wrappingCode, slotBinding.apply(bound.id)));
    }

    public static EResult<Opt<BindSubDynamic>> bindDynamicDefault(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            throw new IllegalStateException("bind_dynamic_default called with absent value in CodeValue");
        }
        if (sourceOf(xx, cv.value().optUnwrap()).optIsNone()) {
            return EResult.ok(Opt.none());
        }
        var vtype = cv.value().optUnwrap().valueType();
        return switch (valueReg(xx, loc, cv)) {
            case EResult.Ok<CodeDynamicReg> result -> EResult.ok(Opt.some(new BindSubDynamic(result.value(), vtype)));
            case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
        };
    }

    public static Opt<ValueDynamicSource> sourceOf(ExprContext xx, Value value) {
        return switch (GenAspectDynamic.getMaybe(xx, value.valueType())) {
            case Opt.Some<AspectDynamic> opt -> opt.value().aspectDynamicSource(xx, value);
            case Opt.None<AspectDynamic> opt -> Opt.none();
        };
    }

    public static Opt<ValueDynamicSource> sourceOf(ExprContext xx, CodeValue cv) {
        if (cv.value().optIsNone()) return Opt.none();
        return sourceOf(xx, cv.value().optUnwrap());
    }

    public static Value valueFromSource(ExprContext xx, Type type, ValueDynamicSource source) {
        return GenAspectDynamic.getMaybe(xx, type).optUnwrap().aspectDynamicValue(xx, type, source);
    }

    public static JavaBytecodeReg sourceReg(JavaBytecodeBuilder b, ValueDynamicSource source, JavaDataDescriptor desc) {
        return switch (source) {
            case ValueDynamicSource.Reg valueDynamicSource -> valueDynamicSource.reg();
            case ValueDynamicSource.Slot valueDynamicSource -> b.load(valueDynamicSource.slot(), desc);
            case ValueDynamicSource.Field valueDynamicSource ->
                CompositeClassEmitter.slotRead(
                        b,
                        valueDynamicSource.klass(),
                        valueDynamicSource.field(),
                        valueDynamicSource.desc(),
                        sourceReg(
                                b,
                                valueDynamicSource.base(),
                                JavaDataDescriptor.fromInternalName(valueDynamicSource.klass())));
            case ValueDynamicSource.Constant valueDynamicSource -> {
                if (desc.isReference())
                    yield b.constString(MustCast.mustCast(String.class, valueDynamicSource.value()));
                yield switch (desc.value()) {
                    case "Z" -> b.constBool(MustCast.mustCast(Boolean.class, valueDynamicSource.value()));
                    case "J" ->
                        b.constLong(MustCast.mustCast(Number.class, valueDynamicSource.value())
                                .longValue());
                    case "F" ->
                        b.constFloat(MustCast.mustCast(Number.class, valueDynamicSource.value())
                                .floatValue());
                    case "D" ->
                        b.constDouble(MustCast.mustCast(Number.class, valueDynamicSource.value())
                                .doubleValue());
                    default ->
                        b.constInt(MustCast.mustCast(Number.class, valueDynamicSource.value())
                                .intValue());
                };
            }
        };
    }

    public static JavaBytecodeReg sourceReg(ExprContext xx, JavaBytecodeBuilder b, ValueDynamic vd) {
        return sourceReg(b, vd.source(), JvmSort.descriptor(xx, vd.type()));
    }

    public static boolean sourceIsPlace(ValueDynamicSource source) {
        return switch (source) {
            case ValueDynamicSource.Reg valueDynamicSource -> false;
            case ValueDynamicSource.Slot valueDynamicSource -> true;
            case ValueDynamicSource.Field valueDynamicSource -> sourceHoldsPlace(valueDynamicSource.base());
            case ValueDynamicSource.Constant valueDynamicSource -> false;
        };
    }

    private static boolean sourceHoldsPlace(ValueDynamicSource base) {
        return switch (base) {
            case ValueDynamicSource.Reg valueDynamicSource ->
                switch (valueDynamicSource.origin()) {
                    case ValueDynamicSourceOrigin.Reference valueDynamicSourceOrigin -> true;
                    case ValueDynamicSourceOrigin.Temporary valueDynamicSourceOrigin -> false;
                };
            case ValueDynamicSource.Slot valueDynamicSource -> true;
            case ValueDynamicSource.Field valueDynamicSource -> sourceHoldsPlace(valueDynamicSource.base());
            case ValueDynamicSource.Constant valueDynamicSource -> false;
        };
    }

    public static EResult<CodeDynamicReg> valueReg(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            throw new IllegalStateException("DynUtil::valueReg: CodeValue has no value");
        }
        var value = cv.value().optUnwrap();
        var sourceOpt = sourceOf(xx, value);
        if (sourceOpt.optIsNone()) {
            return EResult.err(
                    loc,
                    "value of type " + value.valueType().typeDesc() + " has no runtime representation on this target");
        }
        var b = new JavaBytecodeBuilder(loc);
        var codeRes = b.addCode(loc, cv.code());
        if (codeRes.optIsSome()) return EResult.errs(codeRes.optUnwrap());
        return EResult.ok(b.code(sourceReg(b, sourceOpt.optUnwrap(), JvmSort.descriptor(xx, value.valueType()))));
    }

    public static EResult<CodeValue> materializeValue(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "expression has no value to materialize");
        }
        var value = cv.value().optUnwrap();
        var vtype = value.valueType();
        var consumeOpt = GenAspectConsumeDynamic.getMaybe(xx, vtype);
        if (consumeOpt.optIsNone()) {
            return EResult.err(loc, "value of type " + vtype.typeDesc() + " has no runtime form");
        }
        return consumeOpt.optUnwrap().aspectConsumeDynamicToDynamic(xx, loc, cv);
    }

    public static EResult<CodeValue> materializeValue(ExprContext xx, QExprId loc, Type as, CodeValue cv) {
        return switch (Eval.typecheckConvert(xx, loc, TypeForms.registerForm(xx, as), cv)) {
            case EResult.Ok<CodeValue> result -> materializeValue(xx, loc, result.value());
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    public static EResult<CodeDynamicReg> materialize(ExprContext xx, QExprId loc, CodeValue cv) {
        return switch (materializeValue(xx, loc, cv)) {
            case EResult.Ok<CodeValue> result -> valueReg(xx, loc, result.value());
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    public static EResult<CodeDynamicReg> materialize(ExprContext xx, QExprId loc, Type as, CodeValue cv) {
        return switch (materializeValue(xx, loc, as, cv)) {
            case EResult.Ok<CodeValue> result -> valueReg(xx, loc, result.value());
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    public static CodeValue methodRefOn(CodeValue receiver, Type methodType) {
        var source = MustCast.mustCast(
                        ValueDynamic.class, receiver.value().optUnwrap().valueUnderlying())
                .source();
        return new CodeValue(receiver.code(), EvalOutcome.ofValue(new ValueDynamic(source, methodType)));
    }

    public static EResult<CodeValue> consumeThenRestamp(ExprContext xx, QExprId loc, CodeValue cv, Type type) {
        var erb = new Erb(loc);
        var registerOpt = erb.mustEr(registerType(xx, loc, type));
        if (registerOpt.optIsNone()) return erb.failed();
        var register = registerOpt.optUnwrap();
        if (cv.value().optIsSome() && sourceOf(xx, cv.value().optUnwrap()).optIsSome()) {
            return EResult.ok(dynamicCastKeepingSource(xx, cv, register));
        }
        var valueType = cv.value().optUnwrap().valueType();
        var consumedOpt = erb.mustEr(
                GenAspectConstDynamic.getMaybe(xx, valueType).optIsSome()
                        ? materialize(xx, loc, TypeForms.dynamicForm(xx, valueType), cv)
                        : materialize(xx, loc, cv));
        if (consumedOpt.optIsNone()) return erb.failed();
        var consumed = consumedOpt.optUnwrap();
        return EResult.ok(regToValue(xx, consumed.code(), consumed.reg(), register));
    }

    public static EResult<Type> registerType(ExprContext xx, QExprId loc, Type declared) {
        var register = TypeForms.registerForm(xx, declared);
        if (GenAspectDynamic.getMaybe(xx, register).optIsNone()) {
            return EResult.err(loc, "type " + declared.typeDesc() + " has no runtime form");
        }
        return EResult.ok(register);
    }

    public static EResult<CodeValue> registerValue(
            ExprContext xx, QExprId loc, CodeDynamic code, JavaBytecodeReg reg, Type declared) {
        return switch (registerType(xx, loc, declared)) {
            case EResult.Ok<Type> result -> EResult.ok(regToValue(xx, code, reg, result.value()));
            case EResult.Failed<Type> result -> result.failedReerr();
        };
    }

    public static CodeValue dynamicCastKeepingSource(ExprContext xx, CodeValue cv, Type type) {
        var source = sourceOf(xx, cv.value().optUnwrap());
        if (source.optIsNone()) {
            throw new IllegalStateException("DynUtil::dynamicCastKeepingSource: value has no JVM source");
        }
        return dynamicCastWithSource(xx, cv, source.optUnwrap(), type);
    }

    public static CodeValue dynamicCastWithSource(ExprContext xx, CodeValue cv, ValueDynamicSource source, Type type) {
        return new CodeValue(cv.code(), EvalOutcome.ofValue(valueFromSource(xx, type, source)));
    }

    public static boolean dynamicHasCode(ExprContext xx, CodeValue cv) {
        if (!cv.code().codeIsNone()) return true;
        return sourceOf(xx, cv).optIsSome();
    }

    public static EResult<CodeValue> typeConstructRuntime(
            ExprContext xx, QExprId loc, CodeValue self, CodeValue argument, JavaStaticMethodRef construct) {
        CodeDynamicReg arg;
        switch (materialize(xx, loc, GenType.dynamicType(), argument)) {
            case EResult.Ok<CodeDynamicReg> result -> arg = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, self.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var element = b.reg(arg);
        var xxReg = b.getStatic(
                TargetDynamic.evalRootOf(xx), EvalRootEmitter.EXPR_CONTEXT_FIELD, EvalRootEmitter.DESC_EXPR_CONTEXT);
        var out = b.invokeStatic(construct, xxReg, element);
        return EResult.ok(regToValue(xx, b.code(), out, GenType.dynamicType()));
    }

    public static EResult<Type> requireBoxedTypeArgument(ExprContext xx, QExprId loc, String what, Type type) {
        if (GenAspectDynamicBoxed.getMaybe(xx, type).optIsSome()) {
            return EResult.err(
                    loc,
                    what + " cannot be declared with the unboxed primitive " + type.typeDesc()
                            + "; use its boxed type (e.g. types.int_box)");
        }
        return EResult.ok(type);
    }

    public static Type substituteBoxed(ExprContext xx, Type type) {
        return switch (GenAspectDynamicBoxed.getMaybe(xx, type)) {
            case Opt.Some<AspectDynamicBoxed> opt -> opt.value().aspectDynamicBoxedBoxedForm();
            case Opt.None<AspectDynamicBoxed> opt -> type;
        };
    }

    public static CodeValue regToValue(ExprContext xx, CodeDynamic code, JavaBytecodeReg reg, Type type) {
        return regToValue(xx, code, reg, type, new ValueDynamicSourceOrigin.Temporary());
    }

    public static CodeValue constValue(ExprContext xx, Code carried, Type type, Object constant) {
        return new CodeValue(
                carried, EvalOutcome.ofValue(valueFromSource(xx, type, new ValueDynamicSource.Constant(constant))));
    }

    private static CodeValue regToValue(
            ExprContext xx, CodeDynamic code, JavaBytecodeReg reg, Type type, ValueDynamicSourceOrigin origin) {
        return new CodeValue(
                Code.target(code),
                EvalOutcome.ofValue(valueFromSource(xx, type, new ValueDynamicSource.Reg(reg, origin))));
    }

    public static CodeValue regToValue(ExprContext xx, CodeDynamicReg value, Type type) {
        return regToValue(xx, value.code(), value.reg(), type);
    }

    public static EResult<CodeValue> elementUse(
            ExprContext xx, QExprId loc, Type elementType, JavaBytecodeReg element, JavaBytecodeBuilder b) {
        return switch (GenAspectElementUseDynamic.get(xx, loc, elementType)) {
            case EResult.Ok<AspectElementUseDynamic> result ->
                result.value()
                        .aspectElementUseDynamicElementUseDynamic(
                                xx,
                                loc,
                                new ValueDynamicSource.Reg(element, new ValueDynamicSourceOrigin.Temporary()),
                                Code.target(b.code()));
            case EResult.Failed<AspectElementUseDynamic> result -> result.failedReerr();
        };
    }

    public static EResult<CodeValue> dynamicSet(ExprContext xx, QExprId loc, CodeValue self, CodeValue value) {
        if (self.value().optIsNone()) {
            throw new IllegalStateException("dynamicSet called with absent value in self_");
        }
        var selfValue = self.value().optUnwrap();
        var selfSourceOpt = sourceOf(xx, selfValue);
        if (selfSourceOpt.optIsNone() || !sourceIsPlace(selfSourceOpt.optUnwrap())) {
            return EResult.err(loc, "Cannot modify a temporary value: it has no runtime place on the dynamic target");
        }
        CodeDynamicReg valueDyn;
        switch (materialize(xx, loc, selfValue.valueType(), value)) {
            case EResult.Ok<CodeDynamicReg> result -> valueDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var selfCodeRes = b.addCode(loc, self.code());
        if (selfCodeRes.optIsSome()) return EResult.errs(selfCodeRes.optUnwrap());
        switch (selfSourceOpt.optUnwrap()) {
            case ValueDynamicSource.Reg valueDynamicSource ->
                throw new IllegalStateException("dynamicSet: a register is never a place");
            case ValueDynamicSource.Constant valueDynamicSource ->
                throw new IllegalStateException("dynamicSet: a constant is never a place");
            case ValueDynamicSource.Slot valueDynamicSource -> {
                var newValue = b.reg(valueDyn);
                b.store(valueDynamicSource.slot(), newValue);
            }
            case ValueDynamicSource.Field valueDynamicSource -> {
                var base = sourceReg(
                        b, valueDynamicSource.base(), JavaDataDescriptor.fromInternalName(valueDynamicSource.klass()));
                var newValue = b.reg(valueDyn);
                CompositeClassEmitter.slotWrite(
                        b,
                        valueDynamicSource.klass(),
                        valueDynamicSource.field(),
                        valueDynamicSource.desc(),
                        base,
                        newValue);
            }
        }
        return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
    }

    public static boolean referenceIsPlace(ExprContext xx, CodeValue cv) {
        var sourceOpt = sourceOf(xx, cv);
        return sourceOpt.optIsSome() && sourceIsPlace(sourceOpt.optUnwrap());
    }

    public static EResult<CodeValue> referenceMake(ExprContext xx, QExprId loc, CodeValue cv) {
        if (!referenceIsPlace(xx, cv)) {
            return EResult.err(
                    loc,
                    "not a place: the value is a constant or a temporary, it has no runtime place on the dynamic target");
        }
        return EResult.ok(cv);
    }

    public static EResult<CodeValue> referenceRead(ExprContext xx, QExprId loc, CodeValue cv) {
        if (sourceOf(xx, cv).optIsNone()) {
            return EResult.err(loc, "not a reference: the value has no runtime place on the dynamic target");
        }
        return EResult.ok(cv);
    }

    public static EResult<Code> referenceWrite(ExprContext xx, QExprId loc, CodeValue cv, CodeValue value) {
        if (sourceOf(xx, cv).optIsNone()) {
            return EResult.err(loc, "not a reference: the value has no runtime place on the dynamic target");
        }
        return switch (dynamicSet(xx, loc, cv, value)) {
            case EResult.Ok<CodeValue> result -> EResult.ok(result.value().code());
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    public static EResult<CodeValue> referenceMaterialize(ExprContext xx, QExprId loc, CodeValue cv) {
        if (sourceOf(xx, cv).optIsNone()) {
            return EResult.err(loc, "not a reference: the value has no runtime place on the dynamic target");
        }
        return switch (valueReg(xx, loc, cv)) {
            case EResult.Ok<CodeDynamicReg> result ->
                EResult.ok(regToValue(
                        xx,
                        result.value().code(),
                        result.value().reg(),
                        cv.value().optUnwrap().valueType(),
                        new ValueDynamicSourceOrigin.Reference()));
            case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
        };
    }

    public static boolean zeroArgSignature(ExprContext xx, Type argType) {
        return Eval.recordIsEmpty(xx, argType);
    }

    public record Positional(Code carry, TList<CodeDynamicReg> args) {}

    public static EResult<Positional> destructurePositional(
            ExprContext xx, QExprId loc, Type argType, CodeValue converted) {
        var recordOpt = GenAspectRecord.getMaybe(xx, argType);
        if (recordOpt.optIsSome()) {
            if (converted.value().optIsNone()) {
                return EResult.err(loc, "DynUtil::destructurePositional: arg has no compile-time value");
            }
            var fieldTypes = recordOpt.optUnwrap().aspectRecordFieldTypes();
            var convertedValue = converted.value().optUnwrap();
            var fieldCvs = switch (GenAspectRecord.get(xx, loc, convertedValue.valueType())) {
                case EResult.Ok<AspectRecord> result -> result.value().aspectRecordTakeFields(xx, loc, convertedValue);
                case EResult.Failed<AspectRecord> result ->
                    throw new IllegalStateException(
                            "DynUtil::destructurePositional record value: " + result.failedErrors());
            };
            if (fieldTypes.size() != fieldCvs.size()) {
                throw new IllegalStateException(
                        "DynUtil::destructurePositional: record fieldTypes/takeFields size mismatch");
            }
            var args = new TList<CodeDynamicReg>(fieldTypes.size());
            var erb = new Erb(loc);
            for (var entry : fieldTypes.entrySet()) {
                var cvResOpt = fieldCvs.getOpt(entry.getKey());
                if (cvResOpt.optIsNone()) {
                    erb.errPush("DynUtil::destructurePositional: record missing field '"
                            + entry.getKey().constKeyToCanonical() + "'");
                    continue;
                }
                var cvOpt = erb.mustEr(cvResOpt.optUnwrap());
                if (cvOpt.optIsNone()) continue;
                var argDyn = erb.mustEr(materialize(xx, loc, entry.getValue(), cvOpt.optUnwrap()));
                if (argDyn.optIsSome()) args.add(argDyn.optUnwrap());
            }
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            return EResult.ok(new Positional(converted.code(), args));
        }
        return switch (materialize(xx, loc, converted)) {
            case EResult.Ok<CodeDynamicReg> result ->
                EResult.ok(new Positional(Code.none(loc), TList.of(result.value())));
            case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
        };
    }

    public static Opt<QExprId> literalOrigin(ExprContext xx, CodeValue cv) {
        if (cv.value().optIsNone()) return Opt.none();
        var value = cv.value().optUnwrap();
        if (value.valueType()
                .typeAspect(xx, GenTrivialIdentityAspects.TYPE_STRING_CONST_IDENTITY)
                .optIsNone()) return Opt.none();
        return MustCast.mustCast(ValueObjectConst.class, value).origin();
    }

    public static Opt<QExprId> keyOrigin(ExprContext xx, Type argType, CodeValue argument) {
        var recordOpt = GenAspectRecord.getMaybe(xx, argType);
        if (recordOpt.optIsNone()) return literalOrigin(xx, argument);
        var keys = recordOpt.optUnwrap().aspectRecordFieldTypes().keySet();
        if (keys.isEmpty() || argument.value().optIsNone()) return Opt.none();
        var key = keys.iterator().next();
        var value = argument.value().optUnwrap();
        if (AspectLookup.getMaybe(
                        xx,
                        value.valueType(),
                        GenTrivialIdentityAspects.TYPE_COMPOSITE_DYNAMIC_IDENTITY,
                        TypeCompositeDynamic.class)
                .optIsNone()) return Opt.none();
        return switch (MustCast.mustCast(ValueCompositeDynamic.class, value).source()) {
            case CompositeSource.Parts source -> {
                var part = source.parts().getOpt(key);
                if (part.optIsNone()) yield Opt.none();
                yield switch (part.optUnwrap()) {
                    case EResult.Ok<CodeValue> result -> literalOrigin(xx, result.value());
                    case EResult.Mixed<CodeValue> result -> literalOrigin(xx, result.value());
                    case EResult.Errs<CodeValue> result -> Opt.none();
                };
            }
            case CompositeSource.Whole source -> Opt.none();
        };
    }

    public record MethodRefArg(CodeValue receiver, CodeValue methodArgs) {}

    public static EResult<MethodRefArg> methodRefSplitArgument(
            ExprContext xx, QExprId loc, Type argType, CodeValue argument, String desc) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, desc + ": argument has no compile-time value");
        }
        var argVal = argument.value().optUnwrap();
        var paramRecordOpt = GenAspectRecord.getMaybe(xx, argType);
        EResult<CodeValue> receiverRes;
        CodeValue methodArgs;
        if (paramRecordOpt.optIsSome()
                && !ConstKey.allInts(
                        paramRecordOpt.optUnwrap().aspectRecordFieldTypes().keySet())) {
            var recordOpt = GenAspectRecord.getMaybe(xx, argVal.valueType());
            if (recordOpt.optIsNone()) {
                return EResult.err(
                        loc,
                        desc + ": expected a record argument with the receiver in field 'self', got "
                                + argVal.valueType().typeDesc());
            }
            var fieldCvs = recordOpt.optUnwrap().aspectRecordTakeFields(xx, loc, argVal);
            var selfOpt = fieldCvs.getOpt(ConstEval.PIPE_SELF_KEY);
            if (selfOpt.optIsNone()) {
                return EResult.err(
                        loc,
                        desc + ": argument record has no 'self' field for the receiver, got "
                                + argVal.valueType().typeDesc());
            }
            receiverRes = selfOpt.optUnwrap();
            var rest = new TOrderedMap<ConstKey, EResult<CodeValue>>();
            for (var entry : fieldCvs.entrySet()) {
                if (entry.getKey().equals(ConstEval.PIPE_SELF_KEY)) continue;
                rest.put(entry.getKey(), entry.getValue());
            }
            methodArgs = xx.target.targetRecord(xx, loc, Code.none(loc), rest);
        } else if (paramRecordOpt.optIsSome()) {
            var paramKeys = paramRecordOpt.optUnwrap().aspectRecordFieldTypes().keySet();
            var recordOpt = GenAspectRecord.getMaybe(xx, argVal.valueType());
            if (recordOpt.optIsNone()) {
                return EResult.err(
                        loc,
                        desc + ": expected a tuple argument, the receiver first, got "
                                + argVal.valueType().typeDesc());
            }
            var fieldCvs = recordOpt.optUnwrap().aspectRecordTakeFields(xx, loc, argVal);
            if (fieldCvs.size() != paramKeys.size() + 1) {
                return EResult.err(
                        loc,
                        desc + ": expected a tuple argument of " + (paramKeys.size() + 1)
                                + " parts, the receiver first; got " + fieldCvs.size());
            }
            var receiverOpt = fieldCvs.getOpt(ConstKey.ofIndex(0));
            if (receiverOpt.optIsNone()) {
                return EResult.err(loc, desc + ": the argument has no part 0 (the receiver)");
            }
            receiverRes = receiverOpt.optUnwrap();
            var rest = new TOrderedMap<ConstKey, EResult<CodeValue>>();
            for (var key : paramKeys) {
                var partOpt = fieldCvs.getOpt(ConstKey.shiftInt(key, 1));
                if (partOpt.optIsNone()) {
                    return EResult.err(
                            loc,
                            desc + ": the argument has no part "
                                    + ConstKey.shiftInt(key, 1).constKeyToCanonical());
                }
                rest.put(key, partOpt.optUnwrap());
            }
            methodArgs = xx.target.targetRecord(xx, loc, Code.none(loc), rest);
        } else {
            TList<CodeValue> parts;
            switch (Eval.recordParts(xx, loc, argVal, 2, desc + " (receiver, argument)")) {
                case EResult.Ok<TList<CodeValue>> result -> parts = result.value();
                case EResult.Failed<TList<CodeValue>> result -> {
                    return result.failedReerr();
                }
            }
            receiverRes = EResult.ok(parts.get(0));
            methodArgs = parts.get(1);
        }
        var erb = new Erb(loc);
        var receiverOpt = erb.mustEr(receiverRes);
        if (receiverOpt.optIsNone()) return erb.failed();
        var receiver = receiverOpt.optUnwrap();
        var receiverCodeOpt = erb.mustEr(Eval.codeConcat(xx, loc, argument.code(), receiver.code()));
        if (receiverCodeOpt.optIsNone()) return erb.failed();
        return EResult.ok(new MethodRefArg(new CodeValue(receiverCodeOpt.optUnwrap(), receiver.outcome()), methodArgs));
    }
}
