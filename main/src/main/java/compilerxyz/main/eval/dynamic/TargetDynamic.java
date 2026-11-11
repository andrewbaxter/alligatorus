package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.binding.BindingSetterConsumed;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.eval.value.composite.TypeCompositeDynamic;
import compilerxyz.main.eval.value.composite.ValueCompositeDynamic;
import compilerxyz.main.eval.value.expr.TypeExpr;
import compilerxyz.main.eval.value.expr.TypeExprStagedPlaceholder;
import compilerxyz.main.gen.AspectDynamicBoxed;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.IfBranch;
import compilerxyz.main.gen.Target;
import compilerxyz.main.gen.TargetCase;
import compilerxyz.main.gen.TryCatchClause;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import org.objectweb.asm.Opcodes;

public final class TargetDynamic implements Target {
    private static final JavaInternalName INTNAME_DYN_EXCEPTION = JavaInternalName.fromClass(DynException.class);
    private static final JavaDataDescriptor DESC_THROWABLE = JavaDataDescriptor.fromClass(Throwable.class);

    private final Opt<JavaInternalName> evalRoot;

    public TargetDynamic(Opt<JavaInternalName> evalRoot) {
        this.evalRoot = evalRoot;
    }

    public static JavaInternalName evalRootOf(ExprContext xx) {
        var t = MustCast.mustCast(TargetDynamic.class, xx.target);
        if (t.evalRoot.optIsSome()) return t.evalRoot.optUnwrap();
        throw new AssertionError("JVM eval root requested outside a JVM eval root");
    }

    @Override
    public EResult<Code> targetDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.ok(Code.none(loc));
        }
        var value = cv.value().optUnwrap();
        var dropAspect = GenAspectDropDynamic.getMaybe(xx, value.valueType());
        if (dropAspect.optIsSome()) {
            return dropAspect.optUnwrap().aspectDropDynamicDrop(xx, loc, cv);
        }
        return EResult.ok(Code.none(loc));
    }

    @Override
    public EResult<CodeValue> targetReturn(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.ok(cv);
    }

    @Override
    public EResult<Binding> targetInitialBind(ExprContext xx, QExprId loc, Type type) {
        return DynUtil.initialBind(xx, loc, type, new BindingId());
    }

    @Override
    public EResult<CodeValue> targetLower(ExprContext xx, QExprId loc, Value value) {
        return EResult.ok(new CodeValue(Code.none(loc), EvalOutcome.ofValue(value)));
    }

    @Override
    public CodeValue targetRecord(
            ExprContext xx, QExprId loc, Code code, TOrderedMap<ConstKey, EResult<CodeValue>> fields) {
        return TypeCompositeDynamic.compose(xx, code, fields);
    }

    @Override
    public EResult<CodeValue> targetSourceValue(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) return EResult.ok(cv);
        return switch (cv.value().optUnwrap()) {
            case ValueCompositeDynamic components -> components.type().instantiate(xx, loc, cv);
            default -> EResult.ok(cv);
        };
    }

    @Override
    public EResult<ExitValue> targetExitValue(ExprContext xx, QExprId loc, CodeValue cv) {
        var sourcedRes = targetSourceValue(xx, loc, cv);
        if (sourcedRes.hasErrors()) return sourcedRes.reerr();
        var sourced = sourcedRes.requireValue("targetExitValue sourced");
        var carries = sourced.value().optIsSome()
                && DynUtil.sourceOf(sourced.value().optUnwrap()).optIsSome();
        return EResult.ok(new ExitValue(carries, sourced));
    }

    @Override
    public EResult<Code> targetExit(ExprContext xx, QExprId loc, JumpKey dest, Opt<Type> argument, CodeValue value) {
        var b = new JavaBytecodeBuilder(loc);
        if (argument.optIsSome()) {
            var valueRes = DynUtil.valueReg(xx, loc, value);
            if (valueRes.hasErrors()) return valueRes.reerr();
            b.jump(dest, b.reg(valueRes.requireValue("targetExit value")));
        } else {
            var codeRes = b.addCode(loc, value.code());
            if (codeRes.optIsSome()) return EResult.errs(codeRes.optUnwrap());
            b.jump(dest);
        }
        return EResult.ok(Code.target(b.code()));
    }

    @Override
    public EResult<CodeValue> targetLand(ExprContext xx, QExprId loc, JumpKey dest, Opt<Type> argument) {
        var b = new JavaBytecodeBuilder(loc);
        if (argument.optIsNone()) {
            b.land(dest);
            return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
        }
        var type = argument.optUnwrap();
        var param = new JavaBytecodeReg(JvmSort.descriptor(xx, type));
        b.land(dest, param);
        return EResult.ok(DynUtil.regToValue(b.code(), param, type));
    }

    private static BindingId initialBindSlot(Binding binding) {
        return MustCast.mustCast(BindingDynamicSlot.class, binding).bindingDynamicSlotKey();
    }

    public BindResultSlot bindSlot(QExprId loc, BindSubDynamic sub) {
        var key = new BindingId();
        var b = new JavaBytecodeBuilder(loc);
        b.add(sub.value().code());
        b.store(key, sub.value().reg());
        return new BindResultSlot(b.code(), key);
    }

    @Override
    public EResult<CodeValue> targetTryCatchFinally(
            ExprContext xx,
            QExprId loc,
            CodeValue body,
            Opt<TryCatchClause> catch_,
            Opt<JumpKey> catchHandler,
            Opt<Code> finallyNormal) {
        var b = new JavaBytecodeBuilder(loc);
        Opt<Type> resultType = body.value().optIsSome()
                ? Opt.some(body.value().optUnwrap().valueType())
                : catch_.optIsSome() && catch_.optUnwrap().body.value().optIsSome()
                        ? Opt.some(catch_.optUnwrap().body.value().optUnwrap().valueType())
                        : Opt.<Type>none();
        var joinKey = new JumpKey();
        boolean bodyEnds = body.controlEnded();
        var armRes = emitArm(xx, loc, b, body, resultType, joinKey, "try body");
        if (armRes.optIsSome()) return EResult.errs(armRes.optUnwrap());
        boolean allEnd = bodyEnds;
        if (catch_.optIsSome()) {
            var clause = catch_.optUnwrap();
            var handler = catchHandler.optUnwrap();
            var exc = new JavaBytecodeReg(DESC_THROWABLE);
            b.land(handler, exc);
            var isExc = b.instanceOf(INTNAME_DYN_EXCEPTION, exc);
            var isExcKey = new JumpKey();
            b.branch(Opcodes.IFNE, isExcKey, isExc);
            b.athrow(exc);
            b.land(isExcKey);
            var dynExc = b.checkcast(JavaDataDescriptor.fromInternalName(INTNAME_DYN_EXCEPTION), exc);
            var payload = b.getField(INTNAME_DYN_EXCEPTION, "payload", JvmConstants.DESC_OBJECT, dynExc);
            var payloadConsumeRes = GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, clause.excType));
            if (payloadConsumeRes.hasErrors()) return payloadConsumeRes.reerr();
            var payloadDesc = payloadConsumeRes
                    .requireValue("try/catch payload AspectDynamic")
                    .aspectDynamicJvmClass(xx);
            if (payloadDesc.value().startsWith("L") && !payloadDesc.value().equals(JvmConstants.DESC_OBJECT.value())) {
                payload = b.checkcast(payloadDesc, payload);
            }
            b.store(initialBindSlot(clause.binding), payload);
            var catchArmRes = emitArm(xx, loc, b, clause.body, resultType, joinKey, "catch body");
            if (catchArmRes.optIsSome()) return EResult.errs(catchArmRes.optUnwrap());
            allEnd = allEnd && clause.body.controlEnded();
        }
        EvalOutcome outcome;
        Opt<JavaBytecodeReg> resultParam = Opt.none();
        if (allEnd) {
            outcome = EvalOutcome.CONTROL_ENDED;
        } else if (resultType.optIsSome()) {
            var param = new JavaBytecodeReg(JvmSort.descriptor(xx, resultType.optUnwrap()));
            b.land(joinKey, param);
            resultParam = Opt.some(param);
            outcome = EvalOutcome.NO_VALUE;
        } else {
            b.land(joinKey);
            outcome = EvalOutcome.NO_VALUE;
        }
        if (finallyNormal.optIsSome()) {
            var finCast = CodeDynamic.castOpt(loc, finallyNormal.optUnwrap());
            if (finCast.hasErrors()) return finCast.reerr();
            var finDyn = finCast.requireValue("finDyn");
            if (finDyn.optIsSome()) b.add(finDyn.optUnwrap());
        }
        CodeValue out;
        if (resultParam.optIsSome()) {
            out = DynUtil.regToValue(b.code(), resultParam.optUnwrap(), resultType.optUnwrap());
        } else {
            out = new CodeValue(Code.target(b.code()), outcome);
        }
        return EResult.ok(out);
    }

    private static Opt<TList<ExprErr>> emitArm(
            ExprContext xx,
            QExprId loc,
            JavaBytecodeBuilder b,
            CodeValue arm,
            Opt<Type> resultType,
            JumpKey joinKey,
            String what) {
        if (arm.controlEnded()) {
            return b.addCode(loc, arm.code());
        }
        if (resultType.optIsSome()) {
            if (arm.value().optIsNone()) {
                var codeRes = b.addCode(loc, arm.code());
                if (codeRes.optIsSome()) return codeRes;
                b.jump(joinKey, b.constDefault(JvmSort.descriptor(xx, resultType.optUnwrap())));
                return Opt.none();
            }
            var valueRes = DynUtil.materialize(xx, loc, resultType.optUnwrap(), arm);
            if (valueRes.hasErrors()) return valueRes.errorsOpt();
            b.jump(joinKey, b.reg(valueRes.requireValue(what + " value")));
            return Opt.none();
        }
        if (arm.value().optIsSome()) {
            return Opt.some(TList.of(ExprErr.opaque(loc, what + " yields a value while the other arm yields none")));
        }
        var codeRes = b.addCode(loc, arm.code());
        if (codeRes.optIsSome()) return codeRes;
        b.jump(joinKey);
        return Opt.none();
    }

    @Override
    public EResult<Code> targetSeq(QExprId loc, TList<Code> entries) {
        var seq = new JavaBytecodeSequence();
        boolean any = false;
        for (var entry : entries) {
            var dynCast = CodeDynamic.castOpt(loc, entry);
            if (dynCast.hasErrors()) return dynCast.reerr();
            if (dynCast.requireValue("dyn").optIsNone()) continue;
            var dyn = dynCast.requireValue("dyn").optUnwrap();
            seq.add(dyn);
            any = true;
        }
        if (!any) {
            return EResult.ok(Code.none(loc));
        }
        return EResult.ok(Code.target(new CodeDynamic(loc, seq)));
    }

    @Override
    public EResult<Code> targetJump(QExprId loc, JumpKey dest) {
        return EResult.ok(Code.target(new CodeDynamic(loc, new JavaBytecodeJump(dest))));
    }

    @Override
    public EResult<Code> targetGuarded(QExprId loc, JumpKey dest, Code inner) {
        var innerDynCast = CodeDynamic.castOpt(loc, inner);
        if (innerDynCast.hasErrors()) return innerDynCast.reerr();
        if (innerDynCast.requireValue("innerDyn").optIsNone()) {
            return EResult.ok(inner);
        }
        var innerDyn = innerDynCast.requireValue("innerDyn").optUnwrap();
        return EResult.ok(Code.target(new CodeDynamic(loc, new JavaBytecodeGuarded(dest, innerDyn))));
    }

    @Override
    public EResult<Code> targetExcCleanup(
            ExprContext xx, QExprId loc, JumpKey self, Code cleanup, Opt<JumpKey> parent) {
        var b = new JavaBytecodeBuilder(loc);
        var exc = new JavaBytecodeReg(DESC_THROWABLE);
        b.land(self, exc);
        var cleanupDynCast = CodeDynamic.castOpt(loc, cleanup);
        if (cleanupDynCast.hasErrors()) return cleanupDynCast.reerr();
        var cleanupDyn = cleanupDynCast.requireValue("cleanupDyn");
        if (cleanupDyn.optIsSome()) {
            b.add(cleanupDyn.optUnwrap());
        }
        if (parent.optIsSome()) {
            b.jump(parent.optUnwrap(), exc);
        } else {
            b.athrow(exc);
        }
        return EResult.ok(Code.target(b.code()));
    }

    @Override
    public EResult<Code> targetExitTrampoline(
            ExprContext xx, QExprId loc, JumpKey self, Opt<Type> argument, Code cleanup, JumpKey next) {
        var b = new JavaBytecodeBuilder(loc);
        Opt<JavaBytecodeReg> carry = Opt.none();
        if (argument.optIsSome()) {
            var param = new JavaBytecodeReg(JvmSort.descriptor(xx, argument.optUnwrap()));
            carry = Opt.some(param);
            b.land(self, param);
        } else {
            b.land(self);
        }
        var cleanupDynCast = CodeDynamic.castOpt(loc, cleanup);
        if (cleanupDynCast.hasErrors()) return cleanupDynCast.reerr();
        var cleanupDyn = cleanupDynCast.requireValue("cleanupDyn");
        if (cleanupDyn.optIsSome()) {
            b.add(cleanupDyn.optUnwrap());
        }
        if (carry.optIsSome()) {
            b.jump(next, carry.optUnwrap());
        } else {
            b.jump(next);
        }
        return EResult.ok(Code.target(b.code()));
    }

    private record ArmsShape(
            boolean anyValue, boolean allControlEnded, boolean carries, Opt<Value> structural, Opt<Type> resultType) {}

    private EResult<ArmsShape> armsShape(
            ExprContext xx, QExprId loc, TList<CodeValue> arms, boolean elseMissing, String what) {
        boolean anyValue = false;
        boolean anyNoValue = false;
        boolean allControlEnded = true;
        Type resultType = null;
        Opt<Value> structural = Opt.none();
        int sourcedCount = 0;
        int valuedCount = 0;
        for (var arm : arms) {
            switch (arm.outcome()) {
                case EvalOutcome.HasValue h -> {
                    anyValue = true;
                    allControlEnded = false;
                    valuedCount += 1;
                    var sourced = DynUtil.sourceOf(h.value()).optIsSome();
                    if (sourced) sourcedCount += 1;
                    if (resultType == null) {
                        resultType = h.value().valueType();
                        structural = Opt.some(h.value());
                    } else if (sourced && !resultType.typeIsEqual(xx, h.value().valueType())) {
                        return EResult.err(
                                loc,
                                what + ": branch values have different types after sourcing (" + resultType.typeDesc()
                                        + " vs " + h.value().valueType().typeDesc() + ")");
                    }
                }
                case EvalOutcome.NoValue n -> {
                    anyNoValue = true;
                    allControlEnded = false;
                }
                case EvalOutcome.ControlEnded c -> {}
            }
        }
        if (elseMissing) allControlEnded = false;
        if (elseMissing && anyValue) {
            return EResult.err(loc, what + ": branches yield a value but there is no else");
        }
        if (anyValue && anyNoValue) {
            return EResult.err(loc, what + ": some branches yield a value and some don't");
        }
        if (sourcedCount != 0 && sourcedCount != valuedCount) {
            return EResult.err(
                    loc,
                    what + ": some branches yield runtime values and some compile-time ones; cast the compile-time"
                            + " ones to a dynamic type");
        }
        return EResult.ok(new ArmsShape(
                anyValue,
                allControlEnded,
                sourcedCount != 0,
                structural,
                resultType == null ? Opt.<Type>none() : Opt.some(resultType)));
    }

    private static Opt<TList<ExprErr>> emitBranchBody(
            ExprContext xx, QExprId loc, JavaBytecodeBuilder b, CodeValue body, ArmsShape shape, JumpKey endKey) {
        if (body.controlEnded()) {
            return b.addCode(loc, body.code());
        }
        if (shape.carries()) {
            var valueRes = DynUtil.valueReg(xx, loc, body);
            if (valueRes.hasErrors()) return valueRes.errorsOpt();
            b.jump(endKey, b.reg(valueRes.requireValue("branch value")));
            return Opt.none();
        }
        var codeRes = b.addCode(loc, body.code());
        if (codeRes.optIsSome()) return codeRes;
        b.jump(endKey);
        return Opt.none();
    }

    private static CodeValue finishArms(ExprContext xx, JavaBytecodeBuilder b, ArmsShape shape, JumpKey endKey) {
        if (shape.allControlEnded()) {
            return new CodeValue(Code.target(b.code()), EvalOutcome.CONTROL_ENDED);
        }
        if (!shape.anyValue()) {
            b.land(endKey);
            return new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE);
        }
        if (!shape.carries()) {
            b.land(endKey);
            return new CodeValue(
                    Code.target(b.code()),
                    EvalOutcome.ofValue(shape.structural().optUnwrap()));
        }
        var type = shape.resultType().optUnwrap();
        var param = new JavaBytecodeReg(JvmSort.descriptor(xx, type));
        b.land(endKey, param);
        return DynUtil.regToValue(b.code(), param, type);
    }

    private EResult<TList<CodeValue>> sourceArms(ExprContext xx, QExprId loc, TList<CodeValue> arms) {
        var out = new TList<EResult<CodeValue>>(arms.size());
        for (var arm : arms) out.add(targetSourceValue(xx, loc, arm));
        return EResult.collect(out);
    }

    @Override
    public EResult<CodeValue> targetLoop(ExprContext xx, QExprId loc, CodeValue body) {
        var loopKey = new JumpKey();
        var b = new JavaBytecodeBuilder(loc);
        b.land(loopKey);
        var bodyAdd = b.addCode(loc, body.code());
        if (bodyAdd.optIsSome()) return EResult.errs(bodyAdd.optUnwrap());
        boolean ended =
                switch (body.outcome()) {
                    case EvalOutcome.ControlEnded ce -> true;
                    case EvalOutcome.NoValue nv -> false;
                    case EvalOutcome.HasValue hv -> false;
                };
        if (!ended) b.jump(loopKey);
        return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.CONTROL_ENDED));
    }

    @Override
    public EResult<CodeValue> targetIf(ExprContext xx, QExprId loc, TList<IfBranch> conditions, Opt<CodeValue> else_) {
        var rawArms = new TList<CodeValue>();
        for (var branch : conditions) rawArms.add(branch.body);
        if (else_.optIsSome()) rawArms.add(else_.optUnwrap());
        var armsRes = sourceArms(xx, loc, rawArms);
        if (armsRes.hasErrors()) return armsRes.reerr();
        var arms = armsRes.requireValue("targetIf arms");
        var shapeRes = armsShape(xx, loc, arms, else_.optIsNone(), "If");
        if (shapeRes.hasErrors()) return shapeRes.reerr();
        var shape = shapeRes.requireValue("targetIf shape");
        var b = new JavaBytecodeBuilder(loc);
        var endKey = new JumpKey();
        var armErb = new Erb(loc);
        for (int i = 0; i < conditions.size(); i++) {
            var branch = conditions.get(i);
            var condOpt = armErb.mustEr(DynUtil.materialize(xx, loc, new TypeBoolDynamic(), branch.condition));
            if (condOpt.optIsNone()) continue;
            var cond = b.reg(condOpt.optUnwrap());
            var nextKey = new JumpKey();
            b.branch(Opcodes.IFEQ, nextKey, cond);
            var bodyRes = emitBranchBody(xx, loc, b, arms.get(i), shape, endKey);
            if (bodyRes.optIsSome()) armErb.errors().addAll(bodyRes.optUnwrap());
            b.land(nextKey);
        }
        if (else_.optIsSome()) {
            var elseRes = emitBranchBody(xx, loc, b, arms.get(conditions.size()), shape, endKey);
            if (elseRes.optIsSome()) armErb.errors().addAll(elseRes.optUnwrap());
        }
        if (!armErb.errors().isEmpty()) return EResult.errs(armErb.errors());
        return EResult.ok(finishArms(xx, b, shape, endKey));
    }

    @Override
    public EResult<CodeValue> targetMatch(
            ExprContext xx, QExprId loc, CodeValue base, TList<TargetCase> cases, Opt<CodeValue> fallback) {
        var rawArms = new TList<CodeValue>();
        for (var branch : cases) rawArms.add(branch.body);
        if (fallback.optIsSome()) rawArms.add(fallback.optUnwrap());
        var armsRes = sourceArms(xx, loc, rawArms);
        if (armsRes.hasErrors()) return armsRes.reerr();
        var arms = armsRes.requireValue("targetMatch arms");
        var shapeRes = armsShape(xx, loc, arms, false, "Match");
        if (shapeRes.hasErrors()) return shapeRes.reerr();
        var shape = shapeRes.requireValue("targetMatch shape");
        var b = new JavaBytecodeBuilder(loc);
        var baseCodeRes = b.addCode(loc, base.code());
        if (baseCodeRes.optIsSome()) return EResult.errs(baseCodeRes.optUnwrap());
        var endKey = new JumpKey();
        var armErb = new Erb(loc);
        for (int ci = 0; ci < cases.size(); ci++) {
            var branch = cases.get(ci);
            var nextCaseKey = new JumpKey();
            var testOpt = armErb.mustEr(DynUtil.materialize(xx, loc, branch.test));
            if (testOpt.optIsNone()) continue;
            var test = b.reg(testOpt.optUnwrap());
            b.branch(Opcodes.IFEQ, nextCaseKey, test);
            var bodyRes = emitBranchBody(xx, loc, b, arms.get(ci), shape, endKey);
            if (bodyRes.optIsSome()) armErb.errors().addAll(bodyRes.optUnwrap());
            b.land(nextCaseKey);
        }
        if (fallback.optIsSome()) {
            var fbRes = emitBranchBody(xx, loc, b, arms.get(cases.size()), shape, endKey);
            if (fbRes.optIsSome()) armErb.errors().addAll(fbRes.optUnwrap());
        }
        if (!armErb.errors().isEmpty()) return EResult.errs(armErb.errors());
        if (fallback.optIsNone()) {
            var err = b.newInstance(
                    JavaInternalName.of("java/lang/AssertionError"),
                    JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_VOID));
            b.athrow(err);
        }
        return EResult.ok(finishArms(xx, b, shape, endKey));
    }

    @Override
    public EResult<CodeValue> targetStage(
            ExprContext xx,
            QExprId loc,
            StagedExprCell treeCell,
            TList<CodeValue> lowerValues,
            TList<CodeValue> graftValues) {
        if (graftValues.isEmpty()) {
            var constLowers = new TList<Value>(lowerValues.size());
            for (var cv : lowerValues) {
                if (DynUtil.dynamicHasCode(cv)
                        || cv.value().optIsNone()
                        || TypeCompositeDynamic.register(xx, cv.value().optUnwrap())) break;
                constLowers.add(cv.value().optUnwrap());
            }
            if (constLowers.size() == lowerValues.size()) {
                return EResult.<CodeValue>ok(DynRuntime.stageConst(loc, treeCell, constLowers));
            }
        }
        var treeEntry = EvalContext.ExternalEntry.of(
                xx, new BindingId(), new TypeExpr(), new External(new ExternalHost.Staged(treeCell)));
        var b = new JavaBytecodeBuilder(loc);
        var treeReg = b.external(treeEntry);
        var stageErb = new Erb(loc);
        var restElements = new TList<JavaBytecodeReg>();
        for (var lowerCv : lowerValues) {
            if (lowerCv.value().optIsNone()) {
                stageErb.errPush("TargetDynamic::stage: lower CodeValue has no value");
                continue;
            }
            var sourcedRes = targetSourceValue(xx, loc, lowerCv);
            if (sourcedRes.hasErrors()) {
                sourcedRes.drainInto(stageErb.errors());
                continue;
            }
            var cv = sourcedRes.requireValue("TargetDynamic::stage lower sourced");
            if (GenAspectDynamic.getMaybe(xx, cv.value().optUnwrap().valueType())
                    .optIsNone()) {
                var carryRes = b.addCode(loc, cv.code());
                if (carryRes.optIsSome()) {
                    stageErb.errors().addAll(carryRes.optUnwrap());
                    continue;
                }
                var cell = new StagedExprCell(cv.value().optUnwrap());
                var entry = EvalContext.ExternalEntry.of(
                        xx, new BindingId(), new TypeExpr(), new External(new ExternalHost.Staged(cell)));
                restElements.add(b.constNull());
                restElements.add(b.external(entry));
            } else {
                var vtype = cv.value().optUnwrap().valueType();
                var liftCell =
                        new StageLiftCell(loc, xx.vx, xx.importState, xx.scope, vtype, xx.currentExceptionType, this);
                var liftEntry = EvalContext.ExternalEntry.of(
                        xx, new BindingId(), vtype, new External(new ExternalHost.Lift(liftCell)));
                CodeValue hostCv;
                switch (GenAspectDynamicBoxed.getMaybe(xx, vtype)) {
                    case Opt.Some<AspectDynamicBoxed> boxed -> {
                        var boxRes =
                                Eval.typecheckConvert(xx, loc, boxed.value().aspectDynamicBoxedBoxedForm(), cv);
                        if (boxRes.hasErrors()) {
                            boxRes.drainInto(stageErb.errors());
                            continue;
                        }
                        hostCv = boxRes.requireValue("TargetDynamic::stage boxed lower value");
                    }
                    case Opt.None<AspectDynamicBoxed> unboxedNone -> hostCv = cv;
                }
                var innerRes = DynUtil.materialize(xx, loc, hostCv);
                if (innerRes.hasErrors()) {
                    innerRes.drainInto(stageErb.errors());
                    continue;
                }
                restElements.add(b.external(liftEntry));
                restElements.add(b.reg(innerRes.requireValue("stage lower value")));
            }
        }
        for (var cv : graftValues) {
            if (!DynUtil.dynamicHasCode(cv)) {
                var graftCv = new CodeValue(Code.none(loc), cv.outcome());
                var graftType = cv.value().optUnwrap().valueType();
                var entry = EvalContext.ExternalEntry.of(
                        xx, new BindingId(), graftType, new External(new ExternalHost.Graft(graftCv)));
                restElements.add(b.external(entry));
            } else {
                if (cv.value().optIsNone()) {
                    stageErb.errPush("TargetDynamic::stage: dynamic graft CodeValue has no value");
                    continue;
                }
                var innerRes = DynUtil.materialize(xx, loc, cv);
                if (innerRes.hasErrors()) {
                    innerRes.drainInto(stageErb.errors());
                    continue;
                }
                var graftReg = b.reg(innerRes.requireValue("stage graft value"));
                var graftType = cv.value().optUnwrap().valueType();
                if (graftType
                        .typeAspect(xx, GenTrivialIdentityAspects.CODE_VALUE_IDENTITY)
                        .optIsSome()) {
                    restElements.add(graftReg);
                } else {
                    restElements.add(b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_GRAFT_CODE, graftReg));
                }
            }
        }
        if (!stageErb.errors().isEmpty()) return EResult.errs(stageErb.errors());
        var countReg = b.constInt(lowerValues.size());
        var arrayReg = b.newObjectArray(restElements);
        var staged = b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_STAGE, treeReg, countReg, arrayReg);
        return EResult.ok(DynUtil.regToValue(b.code(), staged, new TypeExprStagedPlaceholder()));
    }

    @Override
    public EResult<Opt<Code>> targetCastException(
            ExprContext xx, QExprId loc, JumpKey self, Type calleeExc, Type callerExc, Opt<JumpKey> next) {
        var erb = new Erb(loc);
        var bindingOpt = erb.mustEr(targetInitialBind(xx, loc, calleeExc));
        if (bindingOpt.optIsNone()) return EResult.errs(erb.errors());
        var binding = bindingOpt.optUnwrap();
        var boundCvOpt = erb.mustEr(binding.bindingUse(xx, loc, new BindingSetterConsumed(), Code.none(loc)));
        if (boundCvOpt.optIsNone()) return EResult.errs(erb.errors());
        var castCvOpt = erb.mustErCv(Eval.typecheckConvert(xx, loc, callerExc, boundCvOpt.optUnwrap()));
        if (castCvOpt.optIsNone()) return EResult.errs(erb.errors());
        var castCv = castCvOpt.optUnwrap();
        if (castCv.code().codeIsNone()) {
            return EResult.ok(Opt.<Code>none());
        }
        var b = new JavaBytecodeBuilder(loc);
        var exc = new JavaBytecodeReg(DESC_THROWABLE);
        b.land(self, exc);
        b.store(initialBindSlot(binding), exc);
        var castRes = DynUtil.materialize(xx, loc, castCv);
        if (castRes.hasErrors()) return castRes.reerr();
        var casted = b.reg(castRes.requireValue("cast exception value"));
        if (next.optIsSome()) {
            b.jump(next.optUnwrap(), casted);
        } else {
            b.athrow(casted);
        }
        return EResult.ok(Opt.some(Code.target(b.code())));
    }
}
