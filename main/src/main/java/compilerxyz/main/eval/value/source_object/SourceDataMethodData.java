package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.Scope;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.DynUtil.ArgSignatureSlot;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.argrecord.ArgumentEntry;
import compilerxyz.main.eval.value.argrecord.ArgumentRecordBinding;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class SourceDataMethodData {
    public static Type dynamicType() {
        return GenType.dynamicType();
    }

    public final ConstKey key;

    public final String jvmMethodName;

    public Opt<Type> argType = Opt.none();
    public Opt<Type> retType = Opt.none();
    public Opt<Value> implExpr = Opt.none();
    public Opt<BindingId> innerBindingId = Opt.none();
    public Opt<BindingId> outerBindingId = Opt.none();
    public final TList<EvalContext.ExternalEntry> capturedExternals;
    public Opt<CodeDynamic> compiledBodyCode = Opt.none();
    public Opt<JavaBytecodeReg> compiledBodyResult = Opt.none();

    public Opt<TList<ArgSignatureSlot>> compiledArgSlots = Opt.none();
    public Opt<TList<BindingId>> compiledArgSlotIds = Opt.none();

    public SourceDataMethodData(ConstKey key, String jvmMethodName) {
        this.key = key;
        this.jvmMethodName = jvmMethodName;
        this.capturedExternals = new TList<>();
    }

    public Opt<String> incomplete(String dtName) {
        if (compiledBodyCode.optIsSome() || implExpr.optIsSome()) {
            return Opt.none();
        }
        return Opt.some("Object '" + dtName + "' method " + key.constKeyToCanonical()
                + " has no implementation (impl was not called)");
    }

    public Opt<TList<ExprErr>> finish(
            ExprContext xx,
            String dtName,
            TypeSourceObjectDynamic outerType,
            Type underlyingType,
            String objectInternalName) {
        if (compiledBodyCode.optIsSome()) {
            return Opt.none();
        }
        if (implExpr.optIsNone()) {
            throw new AssertionError(
                    "Object '" + dtName + "' method " + key.constKeyToCanonical() + " finished while incomplete");
        }
        var implExprValue = implExpr.optUnwrap();
        implExpr = Opt.none();
        var implExprAst = MustCast.mustCast(Expr.class, implExprValue);
        var bodyLoc = implExprAst.loc();
        var retT = retType;
        var innerVx = new EvalContext(xx.vx.ix);
        var innerTarget = new TargetDynamic(Opt.some(JavaInternalName.of(objectInternalName)));
        var selfId = new BindingId();
        innerBindingId = Opt.some(selfId);

        var outerId = new BindingId();
        outerBindingId = Opt.some(outerId);
        var bodyScope = new Scope(innerVx);
        bodyScope.pushAll(Eval.bodyBuiltinScope(xx));
        var selfBindErrors = new TList<ExprErr>();
        if (GenAspectInitialBind.getMaybe(xx, outerType).optIsSome()) {
            var outerRes = DynUtil.initialBind(xx, bodyLoc, outerType, outerId);
            if (outerRes.hasErrors()) {
                outerRes.drainInto(selfBindErrors);
            } else {
                bodyScope.pushNamed(new ConstKey.Str("outer"), outerRes.requireValue("outer binding"));
            }
        }
        if (GenAspectInitialBind.getMaybe(xx, underlyingType).optIsSome()) {
            var selfRes = DynUtil.initialBind(xx, bodyLoc, underlyingType, selfId);
            if (selfRes.hasErrors()) {
                selfRes.drainInto(selfBindErrors);
            } else {
                bodyScope.pushNamed(new ConstKey.Str("inner"), selfRes.requireValue("inner binding"));
            }
        }
        if (!selfBindErrors.isEmpty()) return Opt.some(selfBindErrors);
        Opt<TList<ArgSignatureSlot>> argSlotsOut = Opt.none();
        Opt<TList<BindingId>> argSlotIdsOut = Opt.none();
        if (argType.optIsSome()) {
            var argT = argType.optUnwrap();
            var slotsRes = DynUtil.argSignatureSlots(xx, argT);
            if (slotsRes.hasErrors()) return slotsRes.errorsOpt();
            var argSlots = slotsRes.requireValue("SourceDataMethodData::finish argSignatureSlots");
            var argSlotIds = new TList<BindingId>(argSlots.size());
            argSlotsOut = Opt.some(argSlots);
            argSlotIdsOut = Opt.some(argSlotIds);
            var recordOpt = GenAspectRecord.getMaybe(xx, argT);
            if (recordOpt.optIsSome()) {
                var bindErrors = new TList<ExprErr>();
                var fields = new TOrderedMap<ConstKey, ArgumentEntry>();
                for (var entry : recordOpt.optUnwrap().aspectRecordFieldTypes().entrySet()) {
                    var slotId = new BindingId();
                    argSlotIds.add(slotId);
                    var bRes = DynUtil.initialBind(xx, bodyLoc, entry.getValue(), slotId);
                    if (bRes.hasErrors()) {
                        bRes.drainInto(bindErrors);
                        continue;
                    }
                    fields.put(
                            entry.getKey(),
                            new ArgumentEntry(
                                    bRes.requireValue("SourceDataMethodData::finish record field binding"),
                                    entry.getValue()));
                }
                if (!bindErrors.isEmpty()) return Opt.some(bindErrors);
                bodyScope.pushNamed(new ConstKey.Str("arg"), new ArgumentRecordBinding(fields));
            } else {
                var slotId = new BindingId();
                argSlotIds.add(slotId);
                var bRes = DynUtil.initialBind(xx, bodyLoc, argT, slotId);
                if (bRes.hasErrors()) return bRes.errorsOpt();
                bodyScope.pushNamed(
                        new ConstKey.Str("arg"), bRes.requireValue("SourceDataMethodData::finish arg binding"));
            }
        }
        var methodXx = new ExprContext(bodyScope, innerTarget, innerVx, xx.importState, Opt.none(), Opt.none());

        var implResult = ConstEval.constEval(methodXx, implExprAst);
        if (implResult.hasErrors()) {
            return implResult.errorsOpt();
        }
        var implEv = implResult.requireValue("SourceDataMethodData::compile constEval");
        var implCv = implEv.cv();
        var convertedResult = retT.optIsSome()
                ? Eval.typecheckConvert(methodXx, bodyLoc, TypeForms.registerForm(methodXx, retT.optUnwrap()), implCv)
                : EResult.ok(implCv);
        if (convertedResult.hasErrors()) {
            return convertedResult.errorsOpt();
        }
        var convertedCv = convertedResult.requireValue("SourceDataMethodData::compile typecheckConvert");
        CodeDynamic bodyCode;
        Opt<JavaBytecodeReg> bodyResult;
        if (convertedCv.value().optIsSome()) {
            var dynResult = DynUtil.materialize(methodXx, bodyLoc, convertedCv);
            if (dynResult.hasErrors()) {
                return dynResult.errorsOpt();
            }
            var dyn = dynResult.requireValue("SourceDataMethodData::compile materialize");
            bodyCode = dyn.code();
            bodyResult = Opt.some(dyn.reg());
        } else {
            var bodyCodeRes = CodeDynamic.castRequired(
                    bodyLoc,
                    convertedCv.code(),
                    "Data type '" + dtName + "' method " + key.constKeyToCanonical()
                            + " body produced no compile-time value");
            if (bodyCodeRes.hasErrors()) return bodyCodeRes.errorsOpt();
            bodyCode = bodyCodeRes.requireValue("bodyCode");
            if (retT.optIsSome()) {
                return Opt.some(TList.of(ExprErr.opaque(
                        bodyLoc,
                        "Data type '" + dtName + "' method " + key.constKeyToCanonical()
                                + " body produces no value but declares a return type")));
            }
            bodyResult = Opt.none();
        }

        compiledBodyCode = Opt.some(bodyCode);
        compiledBodyResult = bodyResult;
        compiledArgSlots = argSlotsOut;
        compiledArgSlotIds = argSlotIdsOut;
        return Opt.none();
    }
}
