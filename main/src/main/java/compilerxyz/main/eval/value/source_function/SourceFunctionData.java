package compilerxyz.main.eval.value.source_function;

import compilerxyz.main.artifact.ArtifactSupport.ArtifactIdHolder;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.BodyDeclaration;
import compilerxyz.main.eval.CallRecords;
import compilerxyz.main.eval.CallTarget;
import compilerxyz.main.eval.ConstEval;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.DefinitionSet;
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
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.DefSetFunctionsClass;
import compilerxyz.main.eval.dynamic.DefSetFunctionsEmitter;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.argrecord.ArgumentEntry;
import compilerxyz.main.eval.value.argrecord.ArgumentRecordBinding;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class SourceFunctionData implements CallTarget {
    public final ArtifactIdHolder artifactIdCell = new ArtifactIdHolder();
    public final ArtifactIdHolder metadataIdCell = new ArtifactIdHolder();
    public final Unique identity;

    @SuppressWarnings("NullAway.Init")
    public final DefinitionSet set;

    public final Opt<String> name;
    public Opt<String> description = Opt.none();
    public Opt<Type> exceptionType = Opt.none();
    public Opt<Value> implExpr = Opt.none();
    public final QExprId declaration;
    public Opt<Type> argType = Opt.none();
    public Opt<Type> retType = Opt.none();
    public final String jvmMethodName;

    public Opt<DefSetFunctionsClass> compiledClass = Opt.none();

    public Opt<DefSetFunctionsEmitter.FunctionSpec> functionSpec = Opt.none();

    public Opt<TOrderedMap<String, Object>> compiledStaticFieldValues = Opt.none();
    public final TList<EvalContext.ExternalEntry> capturedExternals;

    public SourceFunctionData(
            String name, DefinitionSet set, Unique identity, String jvmMethodName, QExprId declaration) {
        this.jvmMethodName = jvmMethodName;
        this.declaration = declaration;
        this.set = set;
        this.name = Opt.some(name);
        this.identity = identity;
        this.capturedExternals = new TList<>();
    }

    @SuppressWarnings("NullAway")
    public SourceFunctionData(Opt<String> name, Unique identity, String jvmMethodName, QExprId declaration) {
        this.jvmMethodName = jvmMethodName;
        this.declaration = declaration;
        this.identity = identity;
        this.set = (DefinitionSet) null;
        this.name = name;
        this.capturedExternals = new TList<>();
    }

    public void initSetReflectively(DefinitionSet set) {
        try {
            var f = SourceFunctionData.class.getDeclaredField("set");
            f.setAccessible(true);
            f.set(this, set);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("SourceFunctionData.initSetReflectively: failed to write final 'set' field", e);
        }
    }

    public Opt<String> incomplete() {
        if (functionSpec.optIsSome() || compiledClass.optIsSome() || implExpr.optIsSome()) {
            return Opt.none();
        }
        return Opt.some("Definition set function '" + name.optUnwrapOr("(unnamed)")
                + "' has no implementation (impl was not called)");
    }

    @Override
    public Opt<StatementSite> callTargetSite() {
        return Opt.some(CallRecords.siteOf(declaration));
    }

    public Opt<TList<ExprErr>> finish(ExprContext xx) {
        if (functionSpec.optIsSome() || compiledClass.optIsSome()) {
            return Opt.none();
        }
        var nameStr = name.optUnwrapOr("(unnamed)");
        if (implExpr.optIsNone() || argType.optIsNone()) {
            throw new AssertionError("Definition set function '" + nameStr + "' finished while incomplete");
        }
        var implExprValue = implExpr.optUnwrap();
        implExpr = Opt.none();
        var implExprAst = MustCast.mustCast(Expr.class, implExprValue);
        var bodyLoc = implExprAst.loc();
        var argT = argType.optUnwrap();
        var retT = retType;
        var funcSet = set;
        if (funcSet == null) {
            throw new AssertionError("Definition set function '" + nameStr + "' is not attached to a definition set");
        }

        var innerVx = CallRecords.bodyContext(
                xx, new BodyDeclaration.Direct(CallRecords.siteOf(declaration), CallRecords.siteOf(bodyLoc)));
        var innerTarget = new TargetDynamic(
                Opt.some(JavaInternalName.of(DefSetFunctionsEmitter.functionsInternalName(funcSet.defSetId))));

        var bodyScope = new Scope(innerVx);
        bodyScope.pushAll(Eval.bodyBuiltinScope(xx));

        var erb = new Erb(bodyLoc);
        var argSlots = new TList<DefSetFunctionsEmitter.ArgSlot>();
        var recordOpt = GenAspectRecord.getMaybe(xx, argT);
        if (recordOpt.optIsSome()) {
            var fieldTypes = recordOpt.optUnwrap().aspectRecordFieldTypes();
            var fields = new TOrderedMap<ConstKey, ArgumentEntry>();
            for (var entry : fieldTypes.entrySet()) {
                var et = entry.getValue();
                var slotId = new BindingId();
                argSlots.add(new DefSetFunctionsEmitter.ArgSlot(slotId, jvmDescFor(xx, et)));
                var bOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, et, slotId));
                if (bOpt.optIsNone()) continue;
                fields.put(entry.getKey(), new ArgumentEntry(bOpt.optUnwrap(), et));
            }
            if (!erb.errors().isEmpty()) return Opt.some(erb.errors());
            bodyScope.pushNamed(new ConstKey.Str("arg"), new ArgumentRecordBinding(fields));
        } else {
            var slotId = new BindingId();
            argSlots.add(new DefSetFunctionsEmitter.ArgSlot(slotId, jvmDescFor(xx, argT)));
            var bOpt = erb.mustEr(DynUtil.initialBind(xx, declaration, argT, slotId));
            if (bOpt.optIsNone()) return Opt.some(erb.errors());
            bodyScope.pushNamed(new ConstKey.Str("arg"), bOpt.optUnwrap());
        }
        var funcXx = new ExprContext(bodyScope, innerTarget, innerVx, xx.compileConfig, exceptionType, Opt.none());

        var implEvOpt = erb.mustEr(ConstEval.constEvalFunctionBody(funcXx, implExprAst));
        if (implEvOpt.optIsNone()) return Opt.some(erb.errors());
        var implCv = implEvOpt.optUnwrap().cv();
        var convertedResult = retT.optIsSome()
                ? Eval.typecheckConvert(funcXx, bodyLoc, TypeForms.registerForm(funcXx, retT.optUnwrap()), implCv)
                : EResult.ok(implCv);
        var convertedOpt = erb.mustEr(convertedResult);
        if (convertedOpt.optIsNone()) return Opt.some(erb.errors());
        var convertedCv = convertedOpt.optUnwrap();
        CodeDynamic bodyCode;
        Opt<JavaBytecodeReg> bodyResult;
        if (convertedCv.value().optIsSome()) {
            var dynOpt = erb.mustEr(DynUtil.materialize(funcXx, bodyLoc, convertedCv));
            if (dynOpt.optIsNone()) return Opt.some(erb.errors());
            var dyn = dynOpt.optUnwrap();
            bodyCode = dyn.code();
            bodyResult = Opt.some(dyn.reg());
        } else {
            var bodyCodeRes = CodeDynamic.castRequired(
                    bodyLoc,
                    convertedCv.code(),
                    "Definition set function '" + nameStr + "' body produced no compile-time value");
            var bodyCodeOpt = erb.mustEr(bodyCodeRes);
            if (bodyCodeOpt.optIsNone()) return Opt.some(erb.errors());
            bodyCode = bodyCodeOpt.optUnwrap();
            if (retT.optIsSome()) {
                return Opt.some(TList.of(ExprErr.opaque(
                        bodyLoc,
                        "Definition set function '" + nameStr
                                + "' body produces no value but declares a return type")));
            }
            bodyResult = Opt.none();
        }

        var retDesc = retT.optIsNone() ? JavaDataDescriptor.DESC_VOID : jvmDescFor(xx, retT.optUnwrap());
        functionSpec = Opt.some(
                new DefSetFunctionsEmitter.FunctionSpec(jvmMethodName, argSlots, retDesc, bodyCode, bodyResult));
        return Opt.none();
    }

    private static JavaDataDescriptor jvmDescFor(ExprContext xx, Type t) {
        return JvmSort.descriptor(xx, t);
    }
}
