package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.BodyDeclaration;
import compilerxyz.main.eval.CallRecords;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Scope;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.argrecord.ArgumentEntry;
import compilerxyz.main.eval.value.argrecord.ArgumentRecordBinding;
import compilerxyz.main.eval.value.source_interface.InterfaceMethodData;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class SourceObjectInterfaceMethodImplData {
    public final InterfaceMethodData interfaceMethod;

    public final String jvmMethodName;

    public final QExprId declaration;

    public Opt<Value> implExpr = Opt.none();
    public Opt<BindingId> innerBindingId = Opt.none();
    public Opt<BindingId> outerBindingId = Opt.none();
    public final TList<EvalContext.ExternalEntry> capturedExternals;
    public Opt<CodeDynamic> compiledBodyCode = Opt.none();
    public Opt<JavaBytecodeReg> compiledBodyResult = Opt.none();

    public Opt<TList<BindingId>> compiledArgParamIds = Opt.none();

    public Opt<TList<Type>> compiledArgParamTypes = Opt.none();

    public SourceObjectInterfaceMethodImplData(
            InterfaceMethodData interfaceMethod, String jvmMethodName, QExprId declaration) {
        this.interfaceMethod = interfaceMethod;
        this.jvmMethodName = jvmMethodName;
        this.declaration = declaration;
        this.capturedExternals = new TList<>();
    }

    public Opt<TList<ExprErr>> finish(ExprContext xx, TypeSourceObjectDynamic dtData, Type underlyingType) {
        if (compiledBodyCode.optIsSome()) {
            return Opt.none();
        }
        if (implExpr.optIsNone()) {
            return Opt.none();
        }
        var implExprValue = implExpr.optUnwrap();
        implExpr = Opt.none();
        var implExprAst = MustCast.mustCast(Expr.class, implExprValue);
        var bodyLoc = implExprAst.loc();
        var ifaceMethod = interfaceMethod;
        if (ifaceMethod.retType.optIsNone()) {
            throw new AssertionError("Interface method impl for a no-value return is unsupported");
        }
        var retT = ifaceMethod.retType.optUnwrap();
        var innerVx =
                CallRecords.bodyContext(xx, new BodyDeclaration.Impl(ifaceMethod.site, CallRecords.siteOf(bodyLoc)));
        var innerTarget = new TargetDynamic(Opt.some(JavaInternalName.of(dtData.internalName())));
        var selfId = new BindingId();
        innerBindingId = Opt.some(selfId);
        var outerId = new BindingId();
        outerBindingId = Opt.some(outerId);

        var bodyScope = new Scope(innerVx);
        bodyScope.pushAll(Eval.bodyBuiltinScope(xx));
        TypeSourceObjectDynamic outerType = dtData;
        var erb = new Erb(bodyLoc);
        if (GenAspectInitialBind.getMaybe(xx, outerType).optIsSome()) {
            var outerOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, outerType, outerId));
            if (outerOpt.optIsSome()) bodyScope.pushNamed(new ConstKey.Str("outer"), outerOpt.optUnwrap());
        }

        if (GenAspectInitialBind.getMaybe(xx, underlyingType).optIsSome()) {
            var selfOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, underlyingType, selfId));
            if (selfOpt.optIsSome()) bodyScope.pushNamed(new ConstKey.Str("inner"), selfOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return Opt.some(erb.errors());
        var methodArgType = ifaceMethod.argType;
        var argSlotsOpt = erb.mustEr(DynUtil.argSignatureSlots(xx, methodArgType));
        if (argSlotsOpt.optIsNone()) return Opt.some(erb.errors());
        var argSlots = argSlotsOpt.optUnwrap();
        var paramTypes = new TList<Type>(argSlots.size());
        var argParamIds = new TList<BindingId>(argSlots.size());
        for (var slot : argSlots) {
            paramTypes.add(slot.elementType());
            argParamIds.add(new BindingId());
        }
        var recordOpt = GenAspectRecord.getMaybe(xx, methodArgType);
        if (recordOpt.optIsSome()) {
            var fields = new TOrderedMap<ConstKey, ArgumentEntry>();
            int i = 0;
            for (var entry : recordOpt.optUnwrap().aspectRecordFieldTypes().entrySet()) {
                var bOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, entry.getValue(), argParamIds.get(i)));
                i++;
                if (bOpt.optIsNone()) continue;
                fields.put(entry.getKey(), new ArgumentEntry(bOpt.optUnwrap(), entry.getValue()));
            }
            if (!erb.errors().isEmpty()) return Opt.some(erb.errors());
            bodyScope.pushNamed(new ConstKey.Str("arg"), new ArgumentRecordBinding(fields));
        } else {
            if (GenAspectInitialBind.getMaybe(xx, methodArgType).optIsSome()) {
                var bOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, methodArgType, argParamIds.get(0)));
                if (bOpt.optIsNone()) return Opt.some(erb.errors());
                bodyScope.pushNamed(new ConstKey.Str("arg"), bOpt.optUnwrap());
            }
        }
        compiledArgParamTypes = Opt.some(paramTypes);
        var methodXx = new ExprContext(
                bodyScope, innerTarget, innerVx, xx.compileConfig, ifaceMethod.exceptionType, Opt.none());

        var implEvOpt = erb.mustEr(ConstEval.constEvalFunctionBody(methodXx, implExprAst));
        if (implEvOpt.optIsNone()) return Opt.some(erb.errors());
        var implCv = implEvOpt.optUnwrap().cv();
        var convertedOpt =
                erb.mustEr(Eval.typecheckConvert(methodXx, bodyLoc, TypeForms.registerForm(methodXx, retT), implCv));
        if (convertedOpt.optIsNone()) return Opt.some(erb.errors());
        var convertedCv = convertedOpt.optUnwrap();
        CodeDynamic bodyCode;
        Opt<JavaBytecodeReg> bodyResult;
        if (convertedCv.value().optIsSome()) {
            var dynOpt = erb.mustEr(DynUtil.materialize(methodXx, bodyLoc, convertedCv));
            if (dynOpt.optIsNone()) return Opt.some(erb.errors());
            var dyn = dynOpt.optUnwrap();
            bodyCode = dyn.code();
            bodyResult = Opt.some(dyn.reg());
        } else {
            var bodyCodeOpt = erb.mustEr(CodeDynamic.castRequired(
                    bodyLoc, convertedCv.code(), "Interface method impl body produced no compile-time value"));
            if (bodyCodeOpt.optIsNone()) return Opt.some(erb.errors());
            if (!convertedCv.controlEnded()) {
                return Opt.some(TList.of(ExprErr.opaque(
                        bodyLoc,
                        "Interface method " + ifaceMethod.key.constKeyToCanonical()
                                + " impl body produces no value but declares a return type")));
            }
            bodyCode = bodyCodeOpt.optUnwrap();
            bodyResult = Opt.none();
        }

        compiledBodyCode = Opt.some(bodyCode);
        compiledBodyResult = bodyResult;
        compiledArgParamIds = Opt.some(argParamIds);
        return Opt.none();
    }
}
