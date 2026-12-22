package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.BodyDeclaration;
import compilerxyz.main.eval.CallRecords;
import compilerxyz.main.eval.CallTarget;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Expr;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Scope;
import compilerxyz.main.eval.StatementSite;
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

public final class SourceDataMethodData implements CallTarget {
    public static Type dynamicType() {
        return GenType.dynamicType();
    }

    public final ConstKey key;

    public final String jvmMethodName;

    public Opt<Type> argType = Opt.none();
    public Opt<Type> retType = Opt.none();
    public Opt<Type> exceptionType = Opt.none();
    public Opt<Value> implExpr = Opt.none();
    public final QExprId declaration;
    public final Opt<QExprId> keyLiteral;
    public final ArtifactSupport.ArtifactIdHolder metadataIdCell = new ArtifactSupport.ArtifactIdHolder();
    public Opt<BindingId> innerBindingId = Opt.none();
    public Opt<BindingId> outerBindingId = Opt.none();
    public final TList<EvalContext.ExternalEntry> capturedExternals;
    public Opt<CodeDynamic> compiledBodyCode = Opt.none();
    public Opt<JavaBytecodeReg> compiledBodyResult = Opt.none();

    public Opt<TList<ArgSignatureSlot>> compiledArgSlots = Opt.none();
    public Opt<TList<BindingId>> compiledArgSlotIds = Opt.none();

    public SourceDataMethodData(ConstKey key, String jvmMethodName, QExprId declaration, Opt<QExprId> keyLiteral) {
        this.key = key;
        this.declaration = declaration;
        this.keyLiteral = keyLiteral;
        this.jvmMethodName = jvmMethodName;
        this.capturedExternals = new TList<>();
    }

    public String display() {
        var out = new StringBuilder("func(");
        out.append(argType.optMap(Type::typeDesc).optUnwrapOr("()"));
        out.append(')');
        if (retType.optIsSome()) out.append(" -> ").append(retType.optUnwrap().typeDesc());
        return out.toString();
    }

    @Override
    public Opt<StatementSite> callTargetSite() {
        return Opt.some(CallRecords.siteOf(declaration));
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
        var innerVx = CallRecords.bodyContext(
                xx, new BodyDeclaration.Direct(CallRecords.siteOf(declaration), CallRecords.siteOf(bodyLoc)));
        var innerTarget = new TargetDynamic(Opt.some(JavaInternalName.of(objectInternalName)));
        var selfId = new BindingId();
        innerBindingId = Opt.some(selfId);

        var outerId = new BindingId();
        outerBindingId = Opt.some(outerId);
        var bodyScope = new Scope(innerVx);
        bodyScope.pushAll(Eval.bodyBuiltinScope(xx));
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
        Opt<TList<ArgSignatureSlot>> argSlotsOut = Opt.none();
        Opt<TList<BindingId>> argSlotIdsOut = Opt.none();
        if (argType.optIsSome()) {
            var argT = argType.optUnwrap();
            var argSlotsOpt = erb.mustEr(DynUtil.argSignatureSlots(xx, argT));
            if (argSlotsOpt.optIsNone()) return Opt.some(erb.errors());
            var argSlots = argSlotsOpt.optUnwrap();
            var argSlotIds = new TList<BindingId>(argSlots.size());
            argSlotsOut = Opt.some(argSlots);
            argSlotIdsOut = Opt.some(argSlotIds);
            var recordOpt = GenAspectRecord.getMaybe(xx, argT);
            if (recordOpt.optIsSome()) {
                var fields = new TOrderedMap<ConstKey, ArgumentEntry>();
                for (var entry : recordOpt.optUnwrap().aspectRecordFieldTypes().entrySet()) {
                    var slotId = new BindingId();
                    argSlotIds.add(slotId);
                    var bOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, entry.getValue(), slotId));
                    if (bOpt.optIsNone()) continue;
                    fields.put(entry.getKey(), new ArgumentEntry(bOpt.optUnwrap(), entry.getValue()));
                }
                if (!erb.errors().isEmpty()) return Opt.some(erb.errors());
                bodyScope.pushNamed(new ConstKey.Str("arg"), new ArgumentRecordBinding(fields));
            } else {
                var slotId = new BindingId();
                argSlotIds.add(slotId);
                var bOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, argT, slotId));
                if (bOpt.optIsNone()) return Opt.some(erb.errors());
                bodyScope.pushNamed(new ConstKey.Str("arg"), bOpt.optUnwrap());
            }
        }
        var methodXx = new ExprContext(bodyScope, innerTarget, innerVx, xx.compileConfig, exceptionType, Opt.none());

        var implEvOpt = erb.mustEr(ConstEval.constEval(methodXx, implExprAst));
        if (implEvOpt.optIsNone()) return Opt.some(erb.errors());
        var implCv = implEvOpt.optUnwrap().cv();
        var convertedResult = retT.optIsSome()
                ? Eval.typecheckConvert(methodXx, bodyLoc, TypeForms.registerForm(methodXx, retT.optUnwrap()), implCv)
                : EResult.ok(implCv);
        var convertedOpt = erb.mustEr(convertedResult);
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
            var bodyCodeRes = CodeDynamic.castRequired(
                    bodyLoc,
                    convertedCv.code(),
                    "Data type '" + dtName + "' method " + key.constKeyToCanonical()
                            + " body produced no compile-time value");
            var bodyCodeOpt = erb.mustEr(bodyCodeRes);
            if (bodyCodeOpt.optIsNone()) return Opt.some(erb.errors());
            bodyCode = bodyCodeOpt.optUnwrap();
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
