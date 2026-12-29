package compilerxyz.main.eval;

import static compilerxyz.prelude.util.MustCast.mustCast;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.aspect.AspectLiftLookup;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.EvalRootEmitter;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeRenderRefs;
import compilerxyz.main.eval.dynamic.JavaBytecodeSequence;
import compilerxyz.main.eval.dynamic.JavaClassOutput;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.eval.value.string.TypeStringDynamic;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenBuiltinTree;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.main.gen.Value;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.langhelp.SourceModuleToModule;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.lang.reflect.Method;
import org.objectweb.asm.Opcodes;

public final class CompileModule {
    private CompileModule() {}

    public record CompileModuleResult(
            CompileRes res,
            TList<CompileId> deps,
            TList<RemoteOrigin> fetches,
            TList<Compiles.LocalMeta> localData,
            TMap<BindSite, BindUse> binds,
            SiteRecords sites,
            TList<TraceEntry> trace) {}

    public static Compiles.CompileProduct compileModuleProduct(
            GlobalContext gx,
            CompileConfigId compileConfig,
            Sources.SourceResolved.Module resolved,
            TList<CompileId> compilePath,
            SourceSpecAbsolute currentSpec) {
        var cir = compileModuleId(gx, compileConfig, resolved.id(), resolved.module(), compilePath, currentSpec);
        return new Compiles.CompileProduct(
                cir.res(),
                resolved.local(),
                cir.deps(),
                cir.fetches(),
                cir.localData(),
                cir.binds(),
                cir.sites(),
                cir.trace());
    }

    public static CompileModuleResult compileModuleId(
            GlobalContext gx,
            CompileConfigId compileConfig,
            SourceId sourceId,
            SourceModule sourceModule,
            TList<CompileId> compilePath,
            SourceSpecAbsolute currentSpec) {
        var rootLoc = QExprId.root(sourceId, Opt.none());
        var extendedPath = new TList<CompileId>(compilePath.size() + 1);
        extendedPath.addAll(compilePath);
        extendedPath.add(new CompileId(compileConfig, sourceId));
        var cix = new CompileImportContext(gx, compileConfig, sourceId, extendedPath, currentSpec);
        var statements = switch (sourceModule) {
            case SourceModule.V1 v1 -> v1.exprs();
        };
        var misplaced = new TList<ExprErr>();
        for (var statement : statements)
            SourceModuleToModule.annotationsMisplaced(sourceId, statement, true, misplaced);
        if (!misplaced.isEmpty()) {
            var startMs = System.currentTimeMillis();
            return new CompileModuleResult(
                    new CompileRes(startMs, startMs, new TList<>(), cix.local(), new CompileResResult.Err(misplaced)),
                    cix.dependencies,
                    cix.fetches,
                    cix.localData,
                    cix.binds,
                    cix.siteRecords(misplaced),
                    cix.trace.entries());
        }
        Expr rootExpr =
                new Expr(rootLoc, new Expr.Seq(SourceModuleToModule.statementsToExprs(sourceId, statements), true));
        var previousRunning = gx.evalRunningSwap(Opt.none());
        try {
            var excess = lowerExcess(rootExpr, 0, 0);
            if (excess.optIsSome()) {
                for (var i = 0; i < excess.optUnwrap().excess(); i++) {
                    rootExpr = new Expr(excess.optUnwrap().loc(), new Expr.Stage(rootExpr));
                }
            }

            var startMs = System.currentTimeMillis();
            var allLogs = new TList<LogEntry>();
            while (true) {
                boolean isStage = switch (rootExpr.variant()) {
                    case Expr.Stage variant -> true;
                    case Expr.Import variant -> false;
                    case Expr.ImportOverride variant -> false;
                    case Expr.RegisterMetadataSupplementer variant -> false;
                    case Expr.As variant -> false;
                    case Expr.Bind variant -> false;
                    case Expr.Call variant -> false;
                    case Expr.Pipe variant -> false;
                    case Expr.Field variant -> false;
                    case Expr.Loop variant -> false;
                    case Expr.Graft.Pending variant -> false;
                    case Expr.Graft.Evaluated variant -> false;
                    case Expr.If variant -> false;
                    case Expr.Labeled variant -> false;
                    case Expr.Lowered variant -> false;
                    case Expr.Spliced variant -> false;
                    case Expr.Lower variant -> false;
                    case Expr.Match variant -> false;
                    case Expr.OperatorBinary variant -> false;
                    case Expr.OperatorUnary variant -> false;
                    case Expr.Record variant -> false;
                    case Expr.Return variant -> false;
                    case Expr.ScopeUse variant -> false;
                    case Expr.Seq variant -> false;
                    case Expr.Set variant -> false;
                    case Expr.Try variant -> false;
                    case Expr.Tuple variant -> false;
                };
                EvalOutcome evalResult;
                var evalVx = new EvalContext(cix, Opt.none());
                evalBlock:
                {
                    var evalRootLoc = rootExpr.loc();
                    gx.evalRunningSwap(Opt.some(evalVx));
                    var evalRootScope = new Scope(evalVx);
                    var evalBinaryName = "compilerxyz.main.eval.gen.EvalRoot$" + cix.evalRootCounter.next();
                    var evalTarget = new TargetDynamic(
                            Opt.some(JavaInternalName.of(EvalRootEmitter.toInternalName(evalBinaryName))));
                    var evalXx = new ExprContext(
                            evalRootScope,
                            evalTarget,
                            evalVx,
                            cix.compileConfig,
                            Opt.some(TypeListDynamic.ofObject(GenExprErr.dynamicType())),
                            Opt.none());
                    Binding binding;
                    switch (GenBuiltinTree.installRoot(evalXx, evalRootLoc, compileConfig)) {
                        case EResult.Ok<Binding> resultVariant -> binding = resultVariant.value();
                        case EResult.Failed<Binding> resultVariant -> {
                            evalResult = new EvalOutcome.Err(resultVariant.failedErrors());
                            break evalBlock;
                        }
                    }
                    evalXx.vx.ix.builtinScopeRootBinding = Opt.some(binding);
                    evalRootScope.pushAll(Eval.bodyBuiltinScope(evalXx));
                    EvalRes evalRes;
                    switch (ConstEval.constEvalFunctionBody(evalXx, rootExpr)) {
                        case EResult.Ok<EvalRes> resultVariant -> evalRes = resultVariant.value();
                        case EResult.Failed<EvalRes> resultVariant -> {
                            evalResult = new EvalOutcome.Err(resultVariant.failedErrors());
                            break evalBlock;
                        }
                    }
                    var cv = evalRes.cv();
                    Opt<CodeDynamicReg> stage1Code;
                    Opt<Value> rootValue = cv.value();
                    var rootDynamic = rootValue.optIsSome()
                            && GenAspectDynamic.getMaybe(
                                            evalXx, rootValue.optUnwrap().valueType())
                                    .optIsSome();
                    if (!rootDynamic) {
                        Opt<CodeDynamic> codeDyn;
                        switch (CodeDynamic.castOpt(evalRootLoc, cv.code())) {
                            case EResult.Ok<Opt<CodeDynamic>> resultVariant -> codeDyn = resultVariant.value();
                            case EResult.Failed<Opt<CodeDynamic>> resultVariant -> {
                                evalResult = new EvalOutcome.Err(resultVariant.failedErrors());
                                break evalBlock;
                            }
                        }
                        if (codeDyn.optIsNone()) {
                            stage1Code = Opt.none();
                        } else {
                            var nb = new JavaBytecodeBuilder(evalRootLoc);
                            nb.add(codeDyn.optUnwrap());
                            stage1Code = Opt.some(nb.code(nb.constNull()));
                        }
                    } else {
                        switch (DynUtil.materialize(evalXx, evalRootLoc, cv)) {
                            case EResult.Ok<CodeDynamicReg> resultVariant ->
                                stage1Code = Opt.some(resultVariant.value());
                            case EResult.Failed<CodeDynamicReg> resultVariant -> {
                                evalResult = new EvalOutcome.Err(resultVariant.failedErrors());
                                break evalBlock;
                            }
                        }
                    }
                    if (stage1Code.optIsNone()) {
                        evalResult = new EvalOutcome.Ok(rootValue, new TList<>());
                        break evalBlock;
                    }
                    Object rawResult;
                    {
                        var code = stage1Code.optUnwrap();
                        var internalName = EvalRootEmitter.toInternalName(evalBinaryName);
                        var ownerInternal = JavaInternalName.of(internalName);
                        var rootOut = new JavaClassOutput(
                                ownerInternal,
                                Opcodes.V11,
                                Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                                JvmConstants.INTNAME_OBJECT,
                                TList.of());
                        rootOut.declareField(
                                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                                EvalRootEmitter.EXPR_CONTEXT_FIELD,
                                EvalRootEmitter.DESC_EXPR_CONTEXT);
                        var mdescRun = JavaMethodDescriptor.fromParts(JvmConstants.DESC_OBJECT, TList.of());
                        var seq = new JavaBytecodeSequence();
                        var refs = new JavaBytecodeRenderRefs(ownerInternal, "");
                        seq.add(code.code());
                        {
                            var rb = new JavaBytecodeBuilder(CodeLoc.Infallible.INSTANCE);
                            var result = code.reg();
                            if (!result.desc.isReference()) {
                                throw new IllegalStateException("eval root: result is not a reference");
                            }
                            rb.ret(result);
                            seq.add(rb.code());
                        }
                        var context = ownerInternal.value() + ".run";
                        seq.render(
                                rootOut,
                                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                                "run",
                                mdescRun,
                                TList.of(),
                                refs,
                                context);
                        var rootStaticFields = new TOrderedMap<String, Object>();
                        refs.declareFields(rootOut, rootStaticFields);
                        var rootCompiled = rootOut.compiled();
                        var dependencyLoaders = new TList<DefinitionSetClassLoader>();
                        for (var ds : refs.defSets().values()) {
                            switch (ds.install(evalXx, evalRootLoc)) {
                                case EResult.Ok<DefinitionSetClassLoader> resultVariant ->
                                    dependencyLoaders.add(resultVariant.value());
                                case EResult.Failed<DefinitionSetClassLoader> resultVariant -> {
                                    evalResult = new EvalOutcome.Err(resultVariant.failedErrors());
                                    break evalBlock;
                                }
                            }
                        }
                        var loader = DynUtil.classLoaderOrCreate(evalXx.vx.ix, dependencyLoaders);
                        loader.registerCompiled(evalBinaryName, rootCompiled);
                        rootStaticFields.put(EvalRootEmitter.EXPR_CONTEXT_FIELD, evalXx);
                        loader.registerExternals(evalBinaryName, rootStaticFields);
                        Class<?> rootClass;
                        try {
                            rootClass = Class.forName(evalBinaryName, true, loader);
                        } catch (ClassNotFoundException e) {
                            throw new AssertionError("Generated root class " + evalBinaryName + " failed to load", e);
                        }
                        Method runMethod;
                        try {
                            runMethod = rootClass.getDeclaredMethod("run");
                        } catch (NoSuchMethodException e) {
                            throw new AssertionError(
                                    "Generated root class " + evalBinaryName + " has no run method", e);
                        }
                        Object result;
                        switch (EvalRoot.invokeStatic(
                                loader, evalRootLoc, runMethod, "Generated root class " + evalBinaryName)) {
                            case EResult.Ok<Object> resultVariant -> result = resultVariant.value();
                            case EResult.Failed<Object> resultVariant -> {
                                evalResult = new EvalOutcome.Err(resultVariant.failedErrors());
                                break evalBlock;
                            }
                        }
                        rawResult = result;
                    }
                    Opt<Value> finalValue;
                    if (!rootDynamic) {
                        finalValue = rootValue;
                    } else {
                        var liftErb = new Erb(evalRootLoc);
                        var liftAspect = liftErb.mustEr(AspectLiftLookup.get(
                                evalXx, evalRootLoc, rootValue.optUnwrap().valueType()));
                        if (liftAspect.optIsNone()) {
                            evalResult = new EvalOutcome.Err(liftErb.errors());
                            break evalBlock;
                        }
                        var lifted =
                                liftErb.mustEr(liftAspect.optUnwrap().aspectLiftLift(evalXx, evalRootLoc, rawResult));
                        if (lifted.optIsNone()) {
                            evalResult = new EvalOutcome.Err(liftErb.errors());
                            break evalBlock;
                        }
                        finalValue = lifted;
                    }
                    evalResult = new EvalOutcome.Ok(finalValue, evalVx.logs);
                }
                switch (evalResult) {
                    case EvalOutcome.Err evalOutcome -> {
                        allLogs.addAll(evalVx.logs);
                        return new CompileModuleResult(
                                new CompileRes(
                                        startMs,
                                        System.currentTimeMillis(),
                                        allLogs,
                                        cix.local(),
                                        new CompileResResult.Err(evalOutcome.errors())),
                                cix.dependencies,
                                cix.fetches,
                                cix.localData,
                                cix.binds,
                                cix.siteRecords(evalOutcome.errors()),
                                cix.trace.entries());
                    }
                    case EvalOutcome.Ok evalOutcome -> {
                        allLogs.addAll(evalOutcome.logs());
                        if (!isStage) {
                            var vx = new EvalContext(cix, Opt.none());
                            gx.evalRunningSwap(Opt.some(vx));
                            var rootScope = new Scope(vx);
                            var target = new TargetDynamic(Opt.none());
                            var xx = new ExprContext(
                                    rootScope,
                                    target,
                                    vx,
                                    cix.compileConfig,
                                    Opt.some(new TypeStringDynamic()),
                                    Opt.none());
                            if (evalOutcome.value().optIsNone()) {
                                return new CompileModuleResult(
                                        new CompileRes(
                                                startMs,
                                                System.currentTimeMillis(),
                                                allLogs,
                                                cix.local(),
                                                new CompileResResult.Ok(Opt.none())),
                                        cix.dependencies,
                                        cix.fetches,
                                        cix.localData,
                                        cix.binds,
                                        cix.siteRecords(TList.of()),
                                        cix.trace.entries());
                            }
                            Artifact artifact;
                            switch (Exporters.exportValue(
                                    xx, rootLoc, evalOutcome.value().optUnwrap())) {
                                case EResult.Ok<Artifact> resultVariant -> artifact = resultVariant.value();
                                case EResult.Failed<Artifact> resultVariant -> {
                                    return new CompileModuleResult(
                                            new CompileRes(
                                                    startMs,
                                                    System.currentTimeMillis(),
                                                    allLogs,
                                                    cix.local(),
                                                    new CompileResResult.Err(resultVariant.failedErrors())),
                                            cix.dependencies,
                                            cix.fetches,
                                            cix.localData,
                                            cix.binds,
                                            cix.siteRecords(resultVariant.failedErrors()),
                                            cix.trace.entries());
                                }
                            }
                            return new CompileModuleResult(
                                    new CompileRes(
                                            startMs,
                                            System.currentTimeMillis(),
                                            allLogs,
                                            cix.local(),
                                            new CompileResResult.Ok(Opt.some(artifact))),
                                    cix.dependencies,
                                    cix.fetches,
                                    cix.localData,
                                    cix.binds,
                                    cix.siteRecords(TList.of()),
                                    cix.trace.entries());
                        }
                        if (evalOutcome.value().optIsNone()) {
                            var stageErrors = TList.of(new ExprErr(
                                    rootLoc, TList.of(new ExprSubErr.Opaque("Stage yields no expression"))));
                            return new CompileModuleResult(
                                    new CompileRes(
                                            startMs,
                                            System.currentTimeMillis(),
                                            allLogs,
                                            cix.local(),
                                            new CompileResResult.Err(stageErrors)),
                                    cix.dependencies,
                                    cix.fetches,
                                    cix.localData,
                                    cix.binds,
                                    cix.siteRecords(stageErrors),
                                    cix.trace.entries());
                        }
                        rootExpr = mustCast(Expr.class, evalOutcome.value().optUnwrap());
                    }
                }
            }
        } finally {
            gx.evalRunningSwap(previousRunning);
        }
    }

    private record LowerExcess(int excess, QExprId loc) {}

    private static Opt<LowerExcess> maxExcess(Opt<LowerExcess> a, Opt<LowerExcess> b) {
        if (a.optIsNone()) return b;
        if (b.optIsNone()) return a;
        return a.optUnwrap().excess() >= b.optUnwrap().excess() ? a : b;
    }

    private static Opt<LowerExcess> lowerExcess(Expr expr, int sd, int ld) {
        return switch (expr.variant()) {
            case Expr.Lower variant -> {
                var newLd = ld + 1;
                Opt<LowerExcess> own = newLd > sd ? Opt.some(new LowerExcess(newLd - sd, expr.loc())) : Opt.none();
                yield maxExcess(own, lowerExcess(variant.expr(), sd, newLd));
            }
            case Expr.Stage variant -> lowerExcess(variant.expr(), sd + 1, ld);
            case Expr.Import variant -> lowerExcess(variant.arg(), sd, ld);
            case Expr.ImportOverride variant -> lowerExcess(variant.body(), sd + 1, ld);
            case Expr.RegisterMetadataSupplementer variant -> lowerExcess(variant.body(), sd + 1, ld);
            case Expr.Graft variant ->
                switch (variant) {
                    case Expr.Graft.Pending graft -> lowerExcess(graft.expr(), sd, ld);
                    case Expr.Graft.Evaluated graft -> Opt.none();
                };
            case Expr.Lowered variant -> Opt.none();
            case Expr.Spliced variant -> lowerExcess(variant.expr(), sd, ld);
            case Expr.ScopeUse variant -> lowerExcess(variant.key(), sd, ld);
            case Expr.Labeled variant -> lowerExcess(variant.inner(), sd, ld);
            case Expr.Return variant ->
                variant.value().optIsSome() ? lowerExcess(variant.value().optUnwrap(), sd, ld) : Opt.none();
            case Expr.As variant ->
                maxExcess(lowerExcess(variant.base(), sd, ld), lowerExcess(variant.target(), sd, ld));
            case Expr.Call variant ->
                maxExcess(lowerExcess(variant.func(), sd, ld), lowerExcess(variant.arg(), sd, ld));
            case Expr.Pipe variant ->
                maxExcess(
                        maxExcess(lowerExcess(variant.self(), sd, ld), lowerExcess(variant.func(), sd, ld)),
                        lowerExcess(variant.arg(), sd, ld));
            case Expr.Bind variant ->
                maxExcess(lowerExcess(variant.base(), sd, ld), lowerExcess(variant.value(), sd, ld));
            case Expr.Set variant ->
                maxExcess(lowerExcess(variant.base(), sd, ld), lowerExcess(variant.value(), sd, ld));
            case Expr.Field variant ->
                maxExcess(lowerExcess(variant.base(), sd, ld), lowerExcess(variant.key(), sd, ld));
            case Expr.Seq variant -> {
                Opt<LowerExcess> m = Opt.none();
                for (var sub : variant.exprs()) m = maxExcess(m, lowerExcess(sub, sd, ld));
                yield m;
            }
            case Expr.Tuple variant -> {
                Opt<LowerExcess> m = Opt.none();
                for (var sub : variant.elements()) m = maxExcess(m, lowerExcess(sub, sd, ld));
                yield m;
            }
            case Expr.Record variant -> {
                Opt<LowerExcess> m = Opt.none();
                for (var entry : variant.entries()) {
                    m = maxExcess(m, lowerExcess(entry.key(), sd, ld));
                    m = maxExcess(m, lowerExcess(entry.value(), sd, ld));
                }
                yield m;
            }
            case Expr.If variant -> {
                Opt<LowerExcess> m = Opt.none();
                for (var branch : variant.conditions()) {
                    m = maxExcess(m, lowerExcess(branch.condition(), sd, ld));
                    m = maxExcess(m, lowerExcess(branch.body(), sd, ld));
                }
                var el = variant.else_();
                if (el.optIsSome()) {
                    m = maxExcess(m, lowerExcess(el.optUnwrap(), sd, ld));
                }
                yield m;
            }
            case Expr.OperatorBinary variant ->
                maxExcess(lowerExcess(variant.base(), sd, ld), lowerExcess(variant.reference(), sd, ld));
            case Expr.OperatorUnary variant -> lowerExcess(variant.base(), sd, ld);
            case Expr.Loop variant -> lowerExcess(variant.body(), sd, ld);
            case Expr.Match variant -> {
                var x = lowerExcess(variant.base(), sd, ld);
                x = maxExcess(x, lowerExcess(variant.elementKey(), sd, ld));
                for (var c : variant.cases()) {
                    x = maxExcess(x, lowerExcess(c.condition(), sd, ld));
                    x = maxExcess(x, lowerExcess(c.body(), sd, ld));
                }
                var fb = variant.fallback();
                if (fb.optIsSome()) {
                    x = maxExcess(x, lowerExcess(fb.optUnwrap(), sd, ld));
                }
                yield x;
            }
            case Expr.Try variant -> {
                var m = lowerExcess(variant.body(), sd, ld);
                var cc = variant.catchClause();
                if (cc.optIsSome()) {
                    var c = cc.optUnwrap();
                    m = maxExcess(m, lowerExcess(c.bindingName(), sd, ld));
                    m = maxExcess(m, lowerExcess(c.exceptionType(), sd, ld));
                    m = maxExcess(m, lowerExcess(c.body(), sd, ld));
                }
                var fb = variant.finallyBlock();
                if (fb.optIsSome()) {
                    m = maxExcess(m, lowerExcess(fb.optUnwrap(), sd, ld));
                }
                yield m;
            }
        };
    }

    public sealed interface EvalOutcome {

        record Ok(Opt<Value> value, TList<LogEntry> logs) implements EvalOutcome {}

        record Err(TList<ExprErr> errors) implements EvalOutcome {}
    }
}
