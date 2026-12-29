package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.BindingSlotDynamic;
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
import compilerxyz.main.eval.value.expr.TypeExpr;
import compilerxyz.main.gen.AspectDynamic;
import compilerxyz.main.gen.AspectDynamicBoxed;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectDropDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.main.gen.GenAspectInstantiateDynamic;
import compilerxyz.main.gen.GenCodeValue;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.IfBranch;
import compilerxyz.main.gen.Target;
import compilerxyz.main.gen.Target.InitialBindResult;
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
    public EResult<Opt<CodeValue>> targetDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.ok(Opt.none());
        }
        var value = cv.value().optUnwrap();
        var dropAspect = GenAspectDropDynamic.getMaybe(xx, value.valueType());
        if (dropAspect.optIsNone()) {
            return EResult.ok(Opt.none());
        }
        return switch (dropAspect.optUnwrap().aspectDropDynamicDrop(xx, loc, cv)) {
            case EResult.Ok<CodeValue> result -> EResult.ok(Opt.some(result.value()));
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    @Override
    public EResult<CodeValue> targetReturnFunction(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.ok(cv);
    }

    @Override
    public EResult<InitialBindResult> targetInitialBind(ExprContext xx, QExprId loc, Type type) {
        var id = new BindingId();
        return switch (DynUtil.initialBind(xx, loc, type, id)) {
            case EResult.Ok<Binding> result ->
                EResult.ok(new InitialBindResult(result.value(), new BindingSlotDynamic(id)));
            case EResult.Failed<Binding> result -> result.failedReerr();
        };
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
        var instantiate =
                GenAspectInstantiateDynamic.getMaybe(xx, cv.value().optUnwrap().valueType());
        if (instantiate.optIsNone()) return EResult.ok(cv);
        return instantiate.optUnwrap().aspectInstantiateDynamicInstantiate(xx, loc, cv);
    }

    @Override
    public EResult<ExitValue> targetExitValue(ExprContext xx, QExprId loc, CodeValue cv) {
        return switch (targetSourceValue(xx, loc, cv)) {
            case EResult.Ok<CodeValue> result -> {
                var carries = result.value().value().optIsSome()
                        && DynUtil.sourceOf(xx, result.value().value().optUnwrap())
                                .optIsSome();
                yield EResult.ok(new ExitValue(carries, result.value()));
            }
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    @Override
    public EResult<Code> targetExit(ExprContext xx, QExprId loc, JumpKey dest, Opt<Type> argument, CodeValue value) {
        var b = new JavaBytecodeBuilder(loc);
        if (argument.optIsSome()) {
            switch (DynUtil.valueReg(xx, loc, value)) {
                case EResult.Ok<CodeDynamicReg> result -> b.jump(dest, b.reg(result.value()));
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
        } else {
            var codeRes = b.addCode(loc, value.code());
            if (codeRes.optIsSome()) return EResult.errs(codeRes.optUnwrap());
            b.jump(dest);
        }
        return EResult.ok(Code.target(CodeDynamic.MEMBER, b.code()));
    }

    @Override
    public EResult<CodeValue> targetLand(ExprContext xx, QExprId loc, JumpKey dest, Opt<Type> argument) {
        var b = new JavaBytecodeBuilder(loc);
        if (argument.optIsNone()) {
            b.land(dest);
            return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
        }
        var type = argument.optUnwrap();
        if (GenAspectDynamic.getMaybe(xx, TypeForms.registerForm(xx, type)).optIsNone()) {
            return EResult.err(
                    loc, "a value of type " + type.typeDesc() + " reaches runtime code here and has no runtime form");
        }
        var param = new JavaBytecodeReg(JvmSort.descriptor(xx, type));
        b.land(dest, param);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), param, type));
    }

    @Override
    public EResult<CodeValue> targetTryCatchFinally(
            ExprContext xx,
            QExprId loc,
            CodeValue body,
            Opt<TryCatchClause> catch_,
            Opt<JumpKey> catchHandler,
            Opt<Type> resultType,
            Opt<Code> finallyNormal) {
        var b = new JavaBytecodeBuilder(loc);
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
            JavaDataDescriptor payloadDesc;
            switch (GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, clause.excType))) {
                case EResult.Ok<AspectDynamic> result ->
                    payloadDesc = result.value().aspectDynamicJvmClass(xx);
                case EResult.Failed<AspectDynamic> result -> {
                    return result.failedReerr();
                }
            }
            payload = b.checkcastNarrow(payloadDesc, payload);
            b.store(BindingSlotDynamic.idOf(clause.slot), payload);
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
            switch (CodeDynamic.castOpt(loc, finallyNormal.optUnwrap())) {
                case EResult.Ok<Opt<CodeDynamic>> result -> b.add(result.value());
                case EResult.Failed<Opt<CodeDynamic>> result -> {
                    return result.failedReerr();
                }
            }
        }
        CodeValue out;
        if (resultParam.optIsSome()) {
            out = DynUtil.regToValue(xx, b.code(), resultParam.optUnwrap(), resultType.optUnwrap());
        } else {
            out = new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), outcome);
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
            switch (DynUtil.materialize(xx, loc, resultType.optUnwrap(), arm)) {
                case EResult.Ok<CodeDynamicReg> result -> b.jump(joinKey, b.reg(result.value()));
                case EResult.Failed<CodeDynamicReg> result -> {
                    return Opt.some(result.failedErrors());
                }
            }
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
        var erb = new Erb(loc);
        for (var entry : entries) {
            var dynCast = erb.mustEr(CodeDynamic.castOpt(loc, entry));
            if (dynCast.optIsNone()) continue;
            var dyn = dynCast.optUnwrap();
            if (dyn.optIsNone()) continue;
            seq.add(dyn.optUnwrap());
            any = true;
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        if (!any) {
            return EResult.ok(Code.none(loc));
        }
        return EResult.ok(Code.target(CodeDynamic.MEMBER, new CodeDynamic(loc, seq)));
    }

    @Override
    public EResult<Code> targetJump(QExprId loc, JumpKey dest) {
        return EResult.ok(Code.target(CodeDynamic.MEMBER, new CodeDynamic(loc, new JavaBytecodeJump(dest))));
    }

    @Override
    public boolean targetCallsUnwind() {
        return false;
    }

    @Override
    public EResult<Code> targetGuarded(QExprId loc, JumpKey dest, Code inner) {
        return switch (CodeDynamic.castOpt(loc, inner)) {
            case EResult.Ok<Opt<CodeDynamic>> result -> {
                if (result.value().optIsNone()) yield EResult.ok(inner);
                yield EResult.ok(Code.target(
                        CodeDynamic.MEMBER,
                        new CodeDynamic(
                                loc,
                                new JavaBytecodeGuarded(dest, result.value().optUnwrap()))));
            }
            case EResult.Failed<Opt<CodeDynamic>> result -> result.failedReerr();
        };
    }

    @Override
    public EResult<Code> targetExcCleanup(
            ExprContext xx, QExprId loc, JumpKey self, CodeValue cleanup, Opt<JumpKey> parent) {
        var b = new JavaBytecodeBuilder(loc);
        var exc = new JavaBytecodeReg(DESC_THROWABLE);
        b.land(self, exc);
        switch (CodeDynamic.castOpt(loc, cleanup.code())) {
            case EResult.Ok<Opt<CodeDynamic>> result -> b.add(result.value());
            case EResult.Failed<Opt<CodeDynamic>> result -> {
                return result.failedReerr();
            }
        }
        if (cleanup.controlEnded()) {
            return EResult.ok(Code.target(CodeDynamic.MEMBER, b.code()));
        }
        if (parent.optIsSome()) {
            b.jump(parent.optUnwrap(), exc);
        } else {
            b.athrow(exc);
        }
        return EResult.ok(Code.target(CodeDynamic.MEMBER, b.code()));
    }

    @Override
    public EResult<Code> targetExitTrampoline(
            ExprContext xx, QExprId loc, JumpKey self, Opt<Type> argument, CodeValue cleanup, JumpKey next) {
        var b = new JavaBytecodeBuilder(loc);
        Opt<JavaBytecodeReg> carry = Opt.none();
        if (argument.optIsSome()) {
            var param = new JavaBytecodeReg(JvmSort.descriptor(xx, argument.optUnwrap()));
            carry = Opt.some(param);
            b.land(self, param);
        } else {
            b.land(self);
        }
        switch (CodeDynamic.castOpt(loc, cleanup.code())) {
            case EResult.Ok<Opt<CodeDynamic>> result -> b.add(result.value());
            case EResult.Failed<Opt<CodeDynamic>> result -> {
                return result.failedReerr();
            }
        }
        if (cleanup.controlEnded()) {
            return EResult.ok(Code.target(CodeDynamic.MEMBER, b.code()));
        }
        if (carry.optIsSome()) {
            b.jump(next, carry.optUnwrap());
        } else {
            b.jump(next);
        }
        return EResult.ok(Code.target(CodeDynamic.MEMBER, b.code()));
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
                case EvalOutcome.HasValue evalOutcome -> {
                    anyValue = true;
                    allControlEnded = false;
                    valuedCount += 1;
                    var sourced = DynUtil.sourceOf(xx, evalOutcome.value()).optIsSome();
                    if (sourced) sourcedCount += 1;
                    if (resultType == null) {
                        resultType = evalOutcome.value().valueType();
                        structural = Opt.some(evalOutcome.value());
                    } else if (sourced
                            && !resultType.typeIsEqual(xx, evalOutcome.value().valueType())) {
                        return EResult.err(
                                loc,
                                what + ": branch values have different types after sourcing (" + resultType.typeDesc()
                                        + " vs "
                                        + evalOutcome.value().valueType().typeDesc() + ")");
                    }
                }
                case EvalOutcome.NoValue evalOutcome -> {
                    anyNoValue = true;
                    allControlEnded = false;
                }
                case EvalOutcome.ControlEnded evalOutcome -> {}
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
            switch (DynUtil.valueReg(xx, loc, body)) {
                case EResult.Ok<CodeDynamicReg> result -> b.jump(endKey, b.reg(result.value()));
                case EResult.Failed<CodeDynamicReg> result -> {
                    return Opt.some(result.failedErrors());
                }
            }
            return Opt.none();
        }
        var codeRes = b.addCode(loc, body.code());
        if (codeRes.optIsSome()) return codeRes;
        b.jump(endKey);
        return Opt.none();
    }

    private static CodeValue finishArms(ExprContext xx, JavaBytecodeBuilder b, ArmsShape shape, JumpKey endKey) {
        if (shape.allControlEnded()) {
            return new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.CONTROL_ENDED);
        }
        if (!shape.anyValue()) {
            b.land(endKey);
            return new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE);
        }
        if (!shape.carries()) {
            b.land(endKey);
            return new CodeValue(
                    Code.target(CodeDynamic.MEMBER, b.code()),
                    EvalOutcome.ofValue(shape.structural().optUnwrap()));
        }
        var type = shape.resultType().optUnwrap();
        var param = new JavaBytecodeReg(JvmSort.descriptor(xx, type));
        b.land(endKey, param);
        return DynUtil.regToValue(xx, b.code(), param, type);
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
        boolean ended = switch (body.outcome()) {
            case EvalOutcome.ControlEnded evalOutcome -> true;
            case EvalOutcome.NoValue evalOutcome -> false;
            case EvalOutcome.HasValue evalOutcome -> false;
        };
        if (!ended) b.jump(loopKey);
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.CONTROL_ENDED));
    }

    @Override
    public EResult<CodeValue> targetCondition(ExprContext xx, QExprId loc, CodeValue cv) {
        return switch (DynUtil.materialize(xx, loc, new TypeBoolDynamic(), cv)) {
            case EResult.Ok<CodeDynamicReg> result ->
                EResult.ok(DynUtil.regToValue(xx, result.value(), new TypeBoolDynamic()));
            case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
        };
    }

    @Override
    public EResult<CodeValue> targetIf(ExprContext xx, QExprId loc, TList<IfBranch> conditions, Opt<CodeValue> else_) {
        var rawArms = new TList<CodeValue>();
        for (var branch : conditions) rawArms.add(branch.body);
        if (else_.optIsSome()) rawArms.add(else_.optUnwrap());
        var armErb = new Erb(loc);
        var armsOpt = armErb.mustEr(sourceArms(xx, loc, rawArms));
        if (armsOpt.optIsNone()) return armErb.failed();
        var arms = armsOpt.optUnwrap();
        var shapeOpt = armErb.mustEr(armsShape(xx, loc, arms, else_.optIsNone(), "If"));
        if (shapeOpt.optIsNone()) return armErb.failed();
        var shape = shapeOpt.optUnwrap();
        var b = new JavaBytecodeBuilder(loc);
        var endKey = new JumpKey();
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
        var armErb = new Erb(loc);
        var armsOpt = armErb.mustEr(sourceArms(xx, loc, rawArms));
        if (armsOpt.optIsNone()) return armErb.failed();
        var arms = armsOpt.optUnwrap();
        var shapeOpt = armErb.mustEr(armsShape(xx, loc, arms, false, "Match"));
        if (shapeOpt.optIsNone()) return armErb.failed();
        var shape = shapeOpt.optUnwrap();
        var b = new JavaBytecodeBuilder(loc);
        var baseCodeRes = b.addCode(loc, base.code());
        if (baseCodeRes.optIsSome()) return EResult.errs(baseCodeRes.optUnwrap());
        var endKey = new JumpKey();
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
                if (DynUtil.dynamicHasCode(xx, cv)
                        || cv.value().optIsNone()
                        || TypeCompositeDynamic.register(xx, cv.value().optUnwrap())) break;
                constLowers.add(cv.value().optUnwrap());
            }
            if (constLowers.size() == lowerValues.size()) {
                return EResult.<CodeValue>ok(DynRuntime.stageConst(xx, loc, treeCell, constLowers));
            }
        }
        var treeEntry = EvalContext.ExternalEntry.of(
                xx, new BindingId(), new TypeExpr(), new External(new ExternalHost.Staged(treeCell)));
        var b = new JavaBytecodeBuilder(loc);
        var treeReg = b.external(treeEntry);
        var stageErb = new Erb(loc);
        var lowersReg = b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_STAGE_LOWERS, b.constInt(lowerValues.size()));
        for (var lowerCv : lowerValues) {
            if (lowerCv.value().optIsNone()) {
                stageErb.errPush("TargetDynamic::stage: lower CodeValue has no value");
                continue;
            }
            var sourcedOpt = stageErb.mustEr(targetSourceValue(xx, loc, lowerCv));
            if (sourcedOpt.optIsNone()) continue;
            var cv = sourcedOpt.optUnwrap();
            if (GenAspectDynamic.getMaybe(xx, cv.value().optUnwrap().valueType())
                    .optIsNone()) {
                var carryRes = b.addCode(loc, cv.code());
                if (carryRes.optIsSome()) {
                    stageErb.errors().addAll(carryRes.optUnwrap());
                    continue;
                }
                var lowerValue = cv.value().optUnwrap();
                var cell = new StagedExprCell(lowerValue);
                var entry = EvalContext.ExternalEntry.of(
                        xx, new BindingId(), new TypeExpr(), new External(new ExternalHost.Staged(cell)));
                var lowerRef = lowerValue
                                .valueType()
                                .typeAspect(xx, GenTrivialIdentityAspects.TYPE_EXPR_CONST_IDENTITY)
                                .optIsSome()
                        ? GenCodegenDescriptors.DYN_RUNTIME_STAGE_SPLICE
                        : GenCodegenDescriptors.DYN_RUNTIME_STAGE_EMBED;
                lowersReg = b.invokeStatic(lowerRef, lowersReg, b.external(entry));
            } else {
                var vtype = cv.value().optUnwrap().valueType();
                var liftCell =
                        new StageLiftCell(loc, xx.vx, xx.compileConfig, xx.scope, vtype, xx.currentExceptionType, this);
                var liftEntry = EvalContext.ExternalEntry.of(
                        xx, new BindingId(), vtype, new External(new ExternalHost.Lift(liftCell)));
                CodeValue hostCv;
                switch (GenAspectDynamicBoxed.getMaybe(xx, vtype)) {
                    case Opt.Some<AspectDynamicBoxed> opt -> {
                        var boxOpt = stageErb.mustEr(
                                Eval.typecheckConvert(xx, loc, opt.value().aspectDynamicBoxedBoxedForm(), cv));
                        if (boxOpt.optIsNone()) continue;
                        hostCv = boxOpt.optUnwrap();
                    }
                    case Opt.None<AspectDynamicBoxed> opt -> hostCv = cv;
                }
                var innerOpt = stageErb.mustEr(DynUtil.materialize(xx, loc, hostCv));
                if (innerOpt.optIsNone()) continue;
                lowersReg = b.invokeStatic(
                        GenCodegenDescriptors.DYN_RUNTIME_STAGE_LIFT,
                        lowersReg,
                        b.external(liftEntry),
                        b.reg(innerOpt.optUnwrap()));
            }
        }
        var restElements = new TList<JavaBytecodeReg>();
        for (var cv : graftValues) {
            if (!DynUtil.dynamicHasCode(xx, cv)) {
                var graftValue = cv.value().optUnwrap();
                var entry = EvalContext.ExternalEntry.of(
                        xx,
                        new BindingId(),
                        graftValue.valueType(),
                        new External(new ExternalHost.Graft(loc, graftValue)));
                restElements.add(b.external(entry));
            } else {
                if (cv.value().optIsNone()) {
                    stageErb.errPush("TargetDynamic::stage: dynamic graft CodeValue has no value");
                    continue;
                }
                var codeValueOpt = stageErb.mustEr(Eval.typecheckConvert(xx, loc, GenCodeValue.dynamicType(), cv));
                if (codeValueOpt.optIsNone()) continue;
                var innerOpt = stageErb.mustEr(DynUtil.materialize(xx, loc, codeValueOpt.optUnwrap()));
                if (innerOpt.optIsNone()) continue;
                restElements.add(b.reg(innerOpt.optUnwrap()));
            }
        }
        if (!stageErb.errors().isEmpty()) return EResult.errs(stageErb.errors());
        var arrayReg = b.newObjectArray(restElements);
        var staged = b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_STAGE, treeReg, lowersReg, arrayReg);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), staged, new TypeExpr()));
    }

    @Override
    public EResult<Opt<Code>> targetCastException(
            ExprContext xx, QExprId loc, JumpKey self, Type calleeExc, Type callerExc, Opt<JumpKey> next) {
        var erb = new Erb(loc);
        var initialOpt = erb.mustEr(targetInitialBind(xx, loc, calleeExc));
        if (initialOpt.optIsNone()) return EResult.errs(erb.errors());
        var initial = initialOpt.optUnwrap();
        var boundCvOpt = erb.mustEr(initial.binding().bindingUse(xx, loc, new BindingSetterConsumed(), Code.none(loc)));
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
        b.store(BindingSlotDynamic.idOf(initial.slot()), exc);
        var castedOpt = erb.mustEr(DynUtil.materialize(xx, loc, castCv));
        if (castedOpt.optIsNone()) return erb.failed();
        var casted = b.reg(castedOpt.optUnwrap());
        if (next.optIsSome()) {
            b.jump(next.optUnwrap(), casted);
        } else {
            b.athrow(casted);
        }
        return EResult.ok(Opt.some(Code.target(CodeDynamic.MEMBER, b.code())));
    }
}
