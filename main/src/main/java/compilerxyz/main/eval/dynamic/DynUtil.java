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
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.binding.BindingValue;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.eval.value.binding.BindingDynamicBinding;
import compilerxyz.main.eval.value.hosted.TypeHostedConst;
import compilerxyz.main.gen.AspectBind;
import compilerxyz.main.gen.AspectDynamicBoxed;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenAspectTuple;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.lang.reflect.Array;
import java.util.Iterator;
import org.objectweb.asm.Opcodes;

public final class DynUtil {
    private DynUtil() {}

    public record ArgSignatureSlot(Type elementType, JavaDataDescriptor jvmDesc) {}

    public static EResult<Binding> initialBind(ExprContext xx, QExprId loc, Type type, BindingId id) {
        var aspectRes = GenAspectInitialBind.get(xx, loc, type);
        if (aspectRes.hasErrors()) return aspectRes.reerr();
        return aspectRes
                .requireValue("DynUtil.initialBind aspect")
                .aspectInitialBindInitialBind(xx, loc, new BindingSlotDynamic(id));
    }

    public static EResult<TList<ArgSignatureSlot>> argSignatureSlots(ExprContext xx, Type argType) {
        var tupleOpt = GenAspectTuple.getMaybe(xx, argType);
        if (tupleOpt.optIsSome()) {
            var elemTypes = tupleOpt.optUnwrap().aspectTupleElementTypes();
            var out = new TList<ArgSignatureSlot>(elemTypes.size());
            for (var et : elemTypes) {
                out.add(new ArgSignatureSlot(et, JvmSort.descriptor(xx, et)));
            }
            return EResult.ok(out);
        }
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

    public static CodeDynamicReg iteratorNext(QExprId loc, BindingId iteratorSlot, ElementDecode decode) {
        var b = new JavaBytecodeBuilder(loc);
        var it = b.load(iteratorSlot, JavaDataDescriptor.fromClass(Iterator.class));
        var raw = b.invokeInterface(
                JvmConstants.INTNAME_ITERATOR,
                "next",
                JavaMethodDescriptor.fromParts(JvmConstants.DESC_OBJECT, TList.of()),
                it);
        return b.code(decode.elementDecode(b, raw));
    }

    public static EResult<CodeValue> foreachSkeleton(
            QExprId loc, CodeDynamicReg iteratorSetup, BindingId iteratorSlot, CodeDynamic elementBind, Code body) {
        var loopKey = new JumpKey();
        var doneKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.add(iteratorSetup.code());
        b.store(iteratorSlot, iteratorSetup.reg());
        b.land(loopKey);
        var it = b.load(iteratorSlot, JavaDataDescriptor.fromClass(Iterator.class));
        var hasNext = b.invokeInterface(
                JvmConstants.INTNAME_ITERATOR,
                "hasNext",
                JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_BOOL, TList.of()),
                it);
        b.branch(Opcodes.IFEQ, doneKey, hasNext);
        b.add(elementBind);
        var bodyRes = b.addCode(loc, body);
        if (bodyRes.optIsSome()) return EResult.errs(bodyRes.optUnwrap());
        b.jump(loopKey);
        b.land(doneKey);
        return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
    }

    public static Opt<JavaBytecodeReg> invokeStaticFunction(
            ExprContext xx,
            QExprId loc,
            JavaBytecodeBuilder b,
            JavaInternalName klass,
            String methodName,
            JavaMethodDescriptor desc,
            boolean needsEvalContext,
            TList<CodeDynamicReg> args) {
        var regs = new TList<JavaBytecodeReg>();
        if (needsEvalContext) {
            regs.add(b.reg(EvalRootEmitter.loadEvalContext(loc, xx)));
        }
        for (var arg : args) regs.add(b.reg(arg));
        return b.invoke(Opcodes.INVOKESTATIC, klass, methodName, desc, false, regs);
    }

    public static Class<?> hostClass(ExprContext xx, JavaDataDescriptor desc) {
        var d = desc.value;
        return switch (d.charAt(0)) {
            case 'I' -> int.class;
            case 'J' -> long.class;
            case 'S' -> short.class;
            case 'B' -> byte.class;
            case 'F' -> float.class;
            case 'D' -> double.class;
            case 'Z' -> boolean.class;
            case 'C' -> char.class;
            case '[' ->
                Array.newInstance(hostClass(xx, new JavaDataDescriptor(d.substring(1))), 0)
                        .getClass();
            default -> {
                var name = d.substring(1, d.length() - 1).replace('/', '.');
                var loaderOpt = xx.vx.ix.dynamic.classLoader;
                ClassLoader loader = loaderOpt.optIsSome() ? loaderOpt.optUnwrap() : DynRuntime.class.getClassLoader();
                try {
                    yield Class.forName(name, false, loader);
                } catch (ClassNotFoundException e) {
                    throw new AssertionError("ConstHost: host class " + name + " not found", e);
                }
            }
        };
    }

    public static DefinitionSetClassLoader classLoaderOrCreate(
            CompileImportContext ix, TList<DefinitionSetClassLoader> dependencies) {
        return ix.dynamic.classLoaderOrCreate(dependencies);
    }

    public static EResult<TargetDynamic> jvmTarget(ExprContext xx, QExprId loc) {
        return switch (xx.target) {
            case TargetDynamic t -> EResult.ok(t);
            default -> EResult.err(loc, "Value with a JVM representation is being bound under a non-JVM target");
        };
    }

    public static EResult<AspectBind.BindResult> bindViaTarget(ExprContext xx, QExprId loc, CodeValue cv) {
        var valueOpt = cv.value();
        if (valueOpt.optIsNone()) {
            throw new IllegalStateException("bind_via_target called with absent value in CodeValue");
        }
        var vtype = valueOpt.optUnwrap().valueType();
        if (sourceOf(valueOpt.optUnwrap()).optIsNone()) {
            Binding binding = new BindingValue(valueOpt.optUnwrap());
            return EResult.ok(new AspectBind.BindResult(cv.code(), binding));
        }
        var bindDynOpt = GenAspectBindDynamic.getMaybe(xx, vtype);
        if (bindDynOpt.optIsNone()) {
            return EResult.err(loc, "Type (" + vtype.typeDesc() + ") is missing aspect AspectBindDynamic");
        }
        var subRes = bindDynOpt.optUnwrap().aspectBindDynamicBindDynamic(xx, loc, cv);
        if (subRes.hasErrors()) {
            return subRes.reerr();
        }
        var subOpt = subRes.requireValue("DynUtil::bindViaTarget bindDynamic");
        if (subOpt.optIsNone()) {
            return EResult.err(loc, "Type (" + vtype.typeDesc() + ") returned None from AspectBindDynamic");
        }
        var targetRes = jvmTarget(xx, loc);
        if (targetRes.hasErrors()) return targetRes.reerr();
        var bound = targetRes.requireValue("DynUtil::bindViaTarget jvm target").bindSlot(loc, subOpt.optUnwrap());
        Code wrappingCode = Code.target(bound.code);
        Binding binding = new BindingDynamicBinding(bound.id, vtype);
        return EResult.ok(new AspectBind.BindResult(wrappingCode, binding));
    }

    public static EResult<Opt<BindSubDynamic>> bindDynamicDefault(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            throw new IllegalStateException("bind_dynamic_default called with absent value in CodeValue");
        }
        if (sourceOf(cv.value().optUnwrap()).optIsNone()) {
            return EResult.ok(Opt.none());
        }
        var vtype = cv.value().optUnwrap().valueType();
        var dynRes = valueReg(xx, loc, cv);
        if (dynRes.hasErrors()) {
            return dynRes.reerr();
        }
        var dyn = dynRes.requireValue("DynUtil::bindDynamicDefault valueReg");
        return EResult.ok(Opt.some(new BindSubDynamic(dyn, vtype)));
    }

    public static Opt<ValueDynamic> runtimeValue(Value value) {
        return switch (value) {
            case ValueDynamic vd -> Opt.some(vd);
            default -> Opt.none();
        };
    }

    public static Opt<ValueDynamic> runtimeValue(CodeValue cv) {
        if (cv.value().optIsNone()) return Opt.none();
        return runtimeValue(cv.value().optUnwrap());
    }

    public static Opt<ValueDynamicSource> sourceOf(Value value) {
        return runtimeValue(value).optMap(ValueDynamic::source);
    }

    public static JavaBytecodeReg sourceReg(JavaBytecodeBuilder b, ValueDynamicSource source, JavaDataDescriptor desc) {
        return switch (source) {
            case ValueDynamicSource.Reg r -> r.reg();
            case ValueDynamicSource.Slot slot -> b.load(slot.slot(), desc);
            case ValueDynamicSource.Field field ->
                b.getField(
                        field.klass(),
                        field.field(),
                        field.desc(),
                        sourceReg(b, field.base(), JavaDataDescriptor.fromInternalName(field.klass())));
        };
    }

    public static JavaBytecodeReg sourceReg(ExprContext xx, JavaBytecodeBuilder b, ValueDynamic vd) {
        return sourceReg(b, vd.source(), JvmSort.descriptor(xx, vd.type()));
    }

    public static boolean sourceIsPlace(ValueDynamicSource source) {
        return switch (source) {
            case ValueDynamicSource.Reg r -> false;
            case ValueDynamicSource.Slot slot -> true;
            case ValueDynamicSource.Field field -> sourceIsPlace(field.base());
        };
    }

    public static EResult<CodeDynamicReg> valueReg(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            throw new IllegalStateException("DynUtil::valueReg: CodeValue has no value");
        }
        var value = cv.value().optUnwrap();
        var vdOpt = runtimeValue(value);
        if (vdOpt.optIsNone()) {
            return EResult.err(
                    loc,
                    "value of type " + value.valueType().typeDesc() + " has no runtime representation on this target");
        }
        var vd = vdOpt.optUnwrap();
        var b = new JavaBytecodeBuilder(loc);
        var codeRes = b.addCode(loc, cv.code());
        if (codeRes.optIsSome()) return EResult.errs(codeRes.optUnwrap());
        return EResult.ok(b.code(sourceReg(xx, b, vd)));
    }

    public static EResult<CodeDynamicReg> materialize(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "expression has no value to materialize");
        }
        var value = cv.value().optUnwrap();
        var vtype = value.valueType();
        var consumeOpt = GenAspectConsumeDynamic.getMaybe(xx, vtype);
        if (consumeOpt.optIsNone()) {
            var entry = new EvalContext.ExternalEntry(
                    new BindingId(),
                    new TypeHostedConst(vtype),
                    new External(new ExternalHost.HostValue(Value.class, value)));
            var b = new JavaBytecodeBuilder(loc);
            var carryRes = b.addCode(loc, cv.code());
            if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
            return EResult.ok(b.code(b.external(entry)));
        }
        var consumed = consumeOpt.optUnwrap().aspectConsumeDynamicToDynamic(xx, loc, cv);
        if (consumed.hasErrors()) return consumed.reerr();
        return valueReg(xx, loc, consumed.requireValue("DynUtil::materialize consumed"));
    }

    public static EResult<CodeDynamicReg> materialize(ExprContext xx, QExprId loc, Type as, CodeValue cv) {
        var converted = Eval.typecheckConvert(xx, loc, TypeForms.registerForm(xx, as), cv);
        if (converted.hasErrors()) return converted.reerr();
        return materialize(xx, loc, converted.requireValue("DynUtil::materialize convert"));
    }

    public static CodeValue methodRefOn(CodeValue receiver, Type methodType) {
        var source = sourceOf(receiver.value().optUnwrap());
        if (source.optIsNone()) {
            throw new IllegalStateException("DynUtil::methodRefOn: receiver has no JVM source");
        }
        return new CodeValue(receiver.code(), EvalOutcome.ofValue(new ValueDynamic(source.optUnwrap(), methodType)));
    }

    public static EResult<CodeValue> consumeThenRestamp(ExprContext xx, QExprId loc, CodeValue cv, Type type) {
        if (cv.value().optIsSome() && sourceOf(cv.value().optUnwrap()).optIsSome()) {
            return EResult.ok(dynamicCastKeepingSource(cv, TypeHostedConst.of(xx, type)));
        }
        var valueType = cv.value().optUnwrap().valueType();
        var consumedRes = GenAspectConstDynamic.getMaybe(xx, valueType).optIsSome()
                ? materialize(xx, loc, TypeForms.dynamicForm(xx, valueType), cv)
                : materialize(xx, loc, cv);
        if (consumedRes.hasErrors()) return consumedRes.reerr();
        var consumed = consumedRes.requireValue("DynUtil::consumeThenRestamp consumed");
        return EResult.ok(regToValue(consumed.code(), consumed.reg(), TypeHostedConst.of(xx, type)));
    }

    public static CodeValue dynamicCastKeepingSource(CodeValue cv, Type type) {
        var source = sourceOf(cv.value().optUnwrap());
        if (source.optIsNone()) {
            throw new IllegalStateException("DynUtil::dynamicCastKeepingSource: value has no JVM source");
        }
        return new CodeValue(cv.code(), EvalOutcome.ofValue(new ValueDynamic(source.optUnwrap(), type)));
    }

    public static boolean dynamicHasCode(CodeValue cv) {
        if (!cv.code().codeIsNone()) return true;
        return runtimeValue(cv).optIsSome();
    }

    public static EResult<CodeValue> typeConstructRuntime(
            ExprContext xx, QExprId loc, CodeValue self, CodeValue argument, JavaStaticMethodRef construct) {
        var argRes = materialize(xx, loc, GenType.dynamicType(), argument);
        if (argRes.hasErrors()) return argRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, self.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var element = b.reg(argRes.requireValue("DynUtil::typeConstructRuntime element"));
        var xxReg = b.getStatic(
                TargetDynamic.evalRootOf(xx), EvalRootEmitter.EXPR_CONTEXT_FIELD, EvalRootEmitter.DESC_EXPR_CONTEXT);
        var out = b.invokeStatic(construct, xxReg, element);
        return EResult.ok(regToValue(b.code(), out, GenType.dynamicType()));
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
            case Opt.Some<AspectDynamicBoxed> boxedSome -> boxedSome.value().aspectDynamicBoxedBoxedForm();
            case Opt.None<AspectDynamicBoxed> n -> type;
        };
    }

    public static CodeValue regToValue(CodeDynamic code, JavaBytecodeReg reg, Type type) {
        return new CodeValue(
                Code.target(code), EvalOutcome.ofValue(new ValueDynamic(new ValueDynamicSource.Reg(reg), type)));
    }

    public static CodeValue regToValue(CodeDynamicReg value, Type type) {
        return regToValue(value.code(), value.reg(), type);
    }

    public static EResult<CodeValue> dynamicSet(ExprContext xx, QExprId loc, CodeValue self, CodeValue value) {
        if (self.value().optIsNone()) {
            throw new IllegalStateException("dynamicSet called with absent value in self_");
        }
        var selfDyn = MustCast.mustCast(ValueDynamic.class, self.value().optUnwrap());
        var valueRes = materialize(xx, loc, selfDyn.type(), value);
        if (valueRes.hasErrors()) return valueRes.reerr();
        var valueDyn = valueRes.requireValue("DynUtil::dynamicSet value");
        var b = new JavaBytecodeBuilder(loc);
        var selfCodeRes = b.addCode(loc, self.code());
        if (selfCodeRes.optIsSome()) return EResult.errs(selfCodeRes.optUnwrap());
        switch (selfDyn.source()) {
            case ValueDynamicSource.Reg r -> {
                return EResult.err(loc, "Cannot modify a temporary value");
            }
            case ValueDynamicSource.Slot slot -> {
                var newValue = b.reg(valueDyn);
                b.store(slot.slot(), newValue);
            }
            case ValueDynamicSource.Field field -> {
                if (!sourceIsPlace(field)) {
                    return EResult.err(loc, "Cannot modify a temporary value");
                }
                var base = sourceReg(b, field.base(), JavaDataDescriptor.fromInternalName(field.klass()));
                var newValue = b.reg(valueDyn);
                b.putField(field.klass(), field.field(), field.desc(), base, newValue);
            }
        }
        return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
    }

    public static boolean zeroArgSignature(ExprContext xx, Type argType) {
        var tupleOpt = GenAspectTuple.getMaybe(xx, argType);
        if (tupleOpt.optIsSome()) {
            return tupleOpt.optUnwrap().aspectTupleElementTypes().isEmpty();
        }
        return false;
    }

    public record Positional(Code carry, TList<CodeDynamicReg> args) {}

    public static EResult<Positional> destructurePositional(
            ExprContext xx, QExprId loc, Type argType, CodeValue converted) {
        var tupleOpt = GenAspectTuple.getMaybe(xx, argType);
        if (tupleOpt.optIsSome()) {
            if (converted.value().optIsNone()) {
                return EResult.err(loc, "DynUtil::destructurePositional: arg has no compile-time value");
            }
            var elementTypes = tupleOpt.optUnwrap().aspectTupleElementTypes();
            var convertedValue = converted.value().optUnwrap();
            var elemCvs = GenAspectTuple.get(xx, loc, convertedValue.valueType())
                    .requireValue("DynUtil::destructurePositional tuple value")
                    .aspectTupleTakeElements(xx, loc, convertedValue);
            if (elementTypes.size() != elemCvs.size()) {
                throw new IllegalStateException(
                        "DynUtil::destructurePositional: elementTypes/takeElements size mismatch");
            }
            var tupleArgs = destructureFromElements(xx, loc, elementTypes, elemCvs);
            if (tupleArgs.hasErrors()) return tupleArgs.reerr();
            return EResult.ok(new Positional(converted.code(), tupleArgs.requireValue("tuple args")));
        }
        var recordOpt = GenAspectRecord.getMaybe(xx, argType);
        if (recordOpt.optIsSome()) {
            if (converted.value().optIsNone()) {
                return EResult.err(loc, "DynUtil::destructurePositional: arg has no compile-time value");
            }
            var fieldTypes = recordOpt.optUnwrap().aspectRecordFieldTypes();
            var convertedValue = converted.value().optUnwrap();
            var fieldCvs = GenAspectRecord.get(xx, loc, convertedValue.valueType())
                    .requireValue("DynUtil::destructurePositional record value")
                    .aspectRecordTakeFields(xx, loc, convertedValue);
            if (fieldTypes.size() != fieldCvs.size()) {
                throw new IllegalStateException(
                        "DynUtil::destructurePositional: record fieldTypes/takeFields size mismatch");
            }
            var elemTypes = new TList<Type>(fieldTypes.size());
            var elemCvs = new TList<EResult<CodeValue>>(fieldTypes.size());
            for (var entry : fieldTypes.entrySet()) {
                elemTypes.add(entry.getValue());
                var cvResOpt = fieldCvs.getOpt(entry.getKey());
                if (cvResOpt.optIsNone()) {
                    return EResult.err(
                            loc,
                            "DynUtil::destructurePositional: record missing field '"
                                    + entry.getKey().constKeyToCanonical() + "'");
                }
                var cvRes = cvResOpt.optUnwrap();
                elemCvs.add(cvRes);
            }
            var recordArgs = destructureFromElements(xx, loc, elemTypes, elemCvs);
            if (recordArgs.hasErrors()) return recordArgs.reerr();
            return EResult.ok(new Positional(converted.code(), recordArgs.requireValue("record args")));
        }
        var argDyn = materialize(xx, loc, converted);
        if (argDyn.hasErrors()) return argDyn.reerr();
        return EResult.ok(
                new Positional(Code.none(loc), TList.of(argDyn.requireValue("DynUtil::destructurePositional arg"))));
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
        if (paramRecordOpt.optIsSome()) {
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
        } else {
            var paramTupleOpt = GenAspectTuple.getMaybe(xx, argType);
            int expected = paramTupleOpt.optIsSome()
                    ? paramTupleOpt.optUnwrap().aspectTupleElementTypes().size() + 1
                    : 2;
            var tupleOpt = GenAspectTuple.getMaybe(xx, argVal.valueType());
            if (tupleOpt.optIsNone()) {
                return EResult.err(
                        loc, desc + ": expected a tuple argument of " + expected + " elements, the receiver first");
            }
            var elemCvs = tupleOpt.optUnwrap().aspectTupleTakeElements(xx, loc, argVal);
            if (elemCvs.size() != expected) {
                return EResult.err(
                        loc,
                        desc + ": expected a tuple argument of " + expected + " elements, the receiver first; got "
                                + elemCvs.size() + " elements");
            }
            receiverRes = elemCvs.get(0);
            if (paramTupleOpt.optIsSome()) {
                var rest = new TList<EResult<CodeValue>>(elemCvs.size() - 1);
                for (int i = 1; i < elemCvs.size(); i++) rest.add(elemCvs.get(i));
                methodArgs = xx.target.targetTuple(xx, loc, Code.none(loc), rest);
            } else {
                if (elemCvs.get(1).hasErrors()) return elemCvs.get(1).reerr();
                methodArgs = elemCvs.get(1).requireValue("DynUtil::methodRefSplitArgument arg");
            }
        }
        if (receiverRes.hasErrors()) return receiverRes.reerr();
        var receiver = receiverRes.requireValue("DynUtil::methodRefSplitArgument receiver");
        var receiverCode = Eval.codeConcat(xx, loc, argument.code(), receiver.code());
        if (receiverCode.hasErrors()) return receiverCode.reerr();
        return EResult.ok(new MethodRefArg(
                new CodeValue(
                        receiverCode.requireValue("DynUtil::methodRefSplitArgument receiver code"), receiver.outcome()),
                methodArgs));
    }

    private static EResult<TList<CodeDynamicReg>> destructureFromElements(
            ExprContext xx, QExprId loc, TList<Type> elementTypes, TList<EResult<CodeValue>> elemCvs) {
        var out = new TList<CodeDynamicReg>(elementTypes.size());
        for (int i = 0; i < elementTypes.size(); i++) {
            var elemCvRes = elemCvs.get(i);
            if (elemCvRes.hasErrors()) return elemCvRes.reerr();
            var elemCv = elemCvRes.requireValue("DynUtil::destructurePositional element");
            var elemDyn = materialize(xx, loc, elementTypes.get(i), elemCv);
            if (elemDyn.hasErrors()) return elemDyn.reerr();
            out.add(elemDyn.requireValue("DynUtil::destructurePositional elem"));
        }
        return EResult.ok(out);
    }
}
