package compilerxyz.main.eval;

import static compilerxyz.prelude.util.MustCast.mustCast;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.dynamic.CodeDynamic;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.CodeLoc;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.EvalRootEmitter;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeLocTable;
import compilerxyz.main.eval.dynamic.JavaBytecodeRenderRefs;
import compilerxyz.main.eval.dynamic.JavaBytecodeSequence;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.eval.value.string.TypeStringDynamic;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenBuiltinTree;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.main.gen.Value;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.lang.reflect.InvocationTargetException;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

public final class CompileModule {
    private CompileModule() {}

    public record CompileModuleResult(
            CompileRes res, TList<CompileId> deps, TList<CompileId> localDeps, TList<Compiles.LocalMeta> localData) {}

    public static CompileModuleResult compileModuleId(
            GlobalContext gx,
            ImportStateId importState,
            Expr.Module source,
            TList<CompileId> compilePath,
            SourceSpecAbsolute currentSpec) {
        var sourceId =
                switch (source) {
                    case Expr.Module.V1 v1 -> v1.source();
                };
        var rootLoc = QExprId.root(sourceId, Opt.none());
        Expr rootExpr =
                switch (source) {
                    case Expr.Module.V1 v1 -> new Expr(rootLoc, new Expr.Seq(v1.exprs(), true));
                };
        var extendedPath = new TList<CompileId>(compilePath.size() + 1);
        extendedPath.addAll(compilePath);
        extendedPath.add(new CompileId(importState, sourceId));
        var cix = new CompileImportContext(gx, importState, sourceId, extendedPath, currentSpec);

        var excess = lowerExcess(rootExpr, 0, 0);
        if (excess.optIsSome()) {
            for (var i = 0; i < excess.optUnwrap().excess(); i++) {
                rootExpr = new Expr(excess.optUnwrap().loc(), new Expr.Stage(rootExpr));
            }
        }

        var startMs = System.currentTimeMillis();
        var allLogs = new TList<LogEntry>();
        while (true) {
            boolean isStage =
                    switch (rootExpr.variant()) {
                        case Expr.Stage s -> true;
                        case Expr.Import im -> false;
                        case Expr.ImportOverride o -> false;
                        case Expr.As a -> false;
                        case Expr.Bind b -> false;
                        case Expr.Call c -> false;
                        case Expr.Pipe p -> false;
                        case Expr.Field f -> false;
                        case Expr.Loop lp -> false;
                        case Expr.Graft.Pending p -> false;
                        case Expr.Graft.Evaluated g -> false;
                        case Expr.If i -> false;
                        case Expr.Labeled l -> false;
                        case Expr.Lowered l -> false;
                        case Expr.Lower l -> false;
                        case Expr.Match m -> false;
                        case Expr.OperatorBinary o -> false;
                        case Expr.OperatorUnary o -> false;
                        case Expr.Record r -> false;
                        case Expr.Return r -> false;
                        case Expr.ScopeUse s -> false;
                        case Expr.Seq s -> false;
                        case Expr.Set s -> false;
                        case Expr.Try t -> false;
                        case Expr.Tuple t -> false;
                    };
            EvalOutcome evalResult;
            evalBlock:
            {
                var evalRootLoc = rootExpr.loc();
                var evalVx = new EvalContext(cix);
                var evalRootScope = new Scope(evalVx);
                var evalBinaryName = "compilerxyz.main.eval.gen.EvalRoot$" + cix.evalRootCounter.next();
                var evalTarget = new TargetDynamic(
                        Opt.some(JavaInternalName.of(EvalRootEmitter.toInternalName(evalBinaryName))));
                var evalXx = new ExprContext(
                        evalRootScope,
                        evalTarget,
                        evalVx,
                        cix.importState,
                        Opt.some(TypeListDynamic.ofObject(GenExprErr.dynamicType())),
                        Opt.none());
                Binding binding;
                switch (GenBuiltinTree.installRoot(evalXx, evalRootLoc, importState)) {
                    case EResult.Ok<Binding> ok -> binding = ok.value();
                    case EResult.Failed<Binding> f -> {
                        evalResult = new EvalOutcome.Err(f.failedErrors());
                        break evalBlock;
                    }
                }
                evalXx.vx.ix.builtinScopeRootBinding = Opt.some(binding);
                var scopeEntries = new TMap<ConstKey, Binding>();
                scopeEntries.put(new ConstKey.Str(Eval.KEY_BUILTINS), binding);
                for (var entry : scopeEntries.entrySet()) {
                    evalRootScope.pushNamed(entry.getKey(), entry.getValue());
                }
                EvalRes evalRes;
                switch (ConstEval.constEvalFunctionBody(evalXx, rootExpr)) {
                    case EResult.Ok<EvalRes> ok -> evalRes = ok.value();
                    case EResult.Failed<EvalRes> f -> {
                        evalResult = new EvalOutcome.Err(f.failedErrors());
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
                        case EResult.Ok<Opt<CodeDynamic>> ok -> codeDyn = ok.value();
                        case EResult.Failed<Opt<CodeDynamic>> f -> {
                            evalResult = new EvalOutcome.Err(f.failedErrors());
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
                        case EResult.Ok<CodeDynamicReg> ok -> stage1Code = Opt.some(ok.value());
                        case EResult.Failed<CodeDynamicReg> f -> {
                            evalResult = new EvalOutcome.Err(f.failedErrors());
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
                    var locTable = new JavaBytecodeLocTable();
                    var cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
                        @Override
                        protected String getCommonSuperClass(String type1, String type2) {
                            return JvmConstants.INTNAME_OBJECT.value();
                        }
                    };
                    cw.visit(
                            Opcodes.V11,
                            Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                            internalName,
                            null,
                            JvmConstants.INTNAME_OBJECT.value(),
                            null);
                    cw.visitField(
                                    Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                                    EvalRootEmitter.EXPR_CONTEXT_FIELD,
                                    EvalRootEmitter.DESC_EXPR_CONTEXT.value(),
                                    null,
                                    null)
                            .visitEnd();
                    var mdescRun = JavaMethodDescriptor.fromParts(JvmConstants.DESC_OBJECT, TList.of());
                    var seq = new JavaBytecodeSequence();
                    var ownerInternal = JavaInternalName.of(internalName);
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
                            cw,
                            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                            "run",
                            mdescRun,
                            TList.of(),
                            refs,
                            locTable,
                            context);
                    var rootStaticFields = new TOrderedMap<String, Object>();
                    refs.declareFields(cw, rootStaticFields);
                    cw.visitEnd();
                    var bytecode = cw.toByteArray();
                    var dependencyLoaders = new TList<DefinitionSetClassLoader>();
                    for (var ds : refs.defSets().values()) {
                        switch (ds.install(evalXx, evalRootLoc)) {
                            case EResult.Ok<DefinitionSetClassLoader> ok -> dependencyLoaders.add(ok.value());
                            case EResult.Failed<DefinitionSetClassLoader> f -> {
                                evalResult = new EvalOutcome.Err(f.failedErrors());
                                break evalBlock;
                            }
                        }
                    }
                    var loader = DynUtil.classLoaderOrCreate(evalXx.vx.ix, dependencyLoaders);
                    loader.registerClass(evalBinaryName, bytecode);
                    loader.registerLocs(evalBinaryName, locTable.locs());
                    rootStaticFields.put(EvalRootEmitter.EXPR_CONTEXT_FIELD, evalXx);
                    loader.registerExternals(evalBinaryName, rootStaticFields);
                    Class<?> rootClass;
                    try {
                        rootClass = Class.forName(evalBinaryName, true, loader);
                    } catch (ClassNotFoundException e) {
                        throw new AssertionError("Generated root class " + evalBinaryName + " failed to load", e);
                    }
                    Object result;
                    try {
                        result = rootClass.getDeclaredMethod("run").invoke(null);
                    } catch (InvocationTargetException e) {
                        switch (EvalRoot.<Object>thrownErrors(
                                loader, evalRootLoc, e, "Generated root class " + evalBinaryName)) {
                            case EResult.Ok<Object> unexpected ->
                                throw new IllegalStateException("EvalRoot.thrownErrors returned a value");
                            case EResult.Failed<Object> f -> evalResult = new EvalOutcome.Err(f.failedErrors());
                        }
                        break evalBlock;
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError("Generated root class " + evalBinaryName + " invoke failed", e);
                    }
                    rawResult = result;
                }
                Opt<Value> finalValue;
                if (!rootDynamic) {
                    finalValue = rootValue;
                } else {
                    var liftErb = new Erb(evalRootLoc);
                    var liftAspect = liftErb.mustEr(GenAspectLift.get(
                            evalXx, evalRootLoc, rootValue.optUnwrap().valueType()));
                    if (liftAspect.optIsNone()) {
                        evalResult = new EvalOutcome.Err(liftErb.errors());
                        break evalBlock;
                    }
                    var lifted = liftErb.mustEr(liftAspect.optUnwrap().aspectLiftLift(evalXx, evalRootLoc, rawResult));
                    if (lifted.optIsNone()) {
                        evalResult = new EvalOutcome.Err(liftErb.errors());
                        break evalBlock;
                    }
                    finalValue = lifted;
                }
                evalResult = new EvalOutcome.Ok(finalValue, evalVx.logs);
            }
            switch (evalResult) {
                case EvalOutcome.Err err -> {
                    return new CompileModuleResult(
                            new CompileRes(
                                    startMs,
                                    System.currentTimeMillis(),
                                    allLogs,
                                    cix.local(),
                                    new CompileResResult.Err(err.errors())),
                            cix.dependencies,
                            cix.localDependencies,
                            cix.localData);
                }
                case EvalOutcome.Ok ok -> {
                    allLogs.addAll(ok.logs());
                    if (!isStage) {
                        var vx = new EvalContext(cix);
                        var rootScope = new Scope(vx);
                        var target = new TargetDynamic(Opt.none());
                        var xx = new ExprContext(
                                rootScope, target, vx, cix.importState, Opt.some(new TypeStringDynamic()), Opt.none());
                        if (ok.value().optIsNone()) {
                            return new CompileModuleResult(
                                    new CompileRes(
                                            startMs,
                                            System.currentTimeMillis(),
                                            allLogs,
                                            cix.local(),
                                            new CompileResResult.Ok(Opt.none())),
                                    cix.dependencies,
                                    cix.localDependencies,
                                    cix.localData);
                        }
                        Artifact artifact;
                        switch (Exporters.exportValue(xx, rootLoc, ok.value().optUnwrap())) {
                            case EResult.Ok<Artifact> exported -> artifact = exported.value();
                            case EResult.Failed<Artifact> f -> {
                                return new CompileModuleResult(
                                        new CompileRes(
                                                startMs,
                                                System.currentTimeMillis(),
                                                allLogs,
                                                cix.local(),
                                                new CompileResResult.Err(f.failedErrors())),
                                        cix.dependencies,
                                        cix.localDependencies,
                                        cix.localData);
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
                                cix.localDependencies,
                                cix.localData);
                    }
                    if (ok.value().optIsNone()) {
                        return new CompileModuleResult(
                                new CompileRes(
                                        startMs,
                                        System.currentTimeMillis(),
                                        allLogs,
                                        cix.local(),
                                        new CompileResResult.Err(TList.of(new ExprErr(
                                                rootLoc,
                                                TList.of(new ExprSubErr.Opaque("Stage yields no expression")))))),
                                cix.dependencies,
                                cix.localDependencies,
                                cix.localData);
                    }
                    rootExpr = mustCast(Expr.class, ok.value().optUnwrap());
                }
            }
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
            case Expr.Lower l -> {
                var newLd = ld + 1;
                Opt<LowerExcess> own = newLd > sd ? Opt.some(new LowerExcess(newLd - sd, expr.loc())) : Opt.none();
                yield maxExcess(own, lowerExcess(l.expr(), sd, newLd));
            }
            case Expr.Stage s -> lowerExcess(s.expr(), sd + 1, ld);
            case Expr.Import im -> lowerExcess(im.arg(), sd, ld);
            case Expr.ImportOverride o -> lowerExcess(o.body(), sd + 1, ld);
            case Expr.Graft g ->
                switch (g) {
                    case Expr.Graft.Pending p -> lowerExcess(p.expr(), sd, ld);
                    case Expr.Graft.Evaluated e -> Opt.none();
                };
            case Expr.Lowered lit -> Opt.none();
            case Expr.ScopeUse u -> lowerExcess(u.key(), sd, ld);
            case Expr.Labeled lb -> lowerExcess(lb.inner(), sd, ld);
            case Expr.Return rt ->
                rt.value().optIsSome() ? lowerExcess(rt.value().optUnwrap(), sd, ld) : Opt.none();
            case Expr.As a -> maxExcess(lowerExcess(a.base(), sd, ld), lowerExcess(a.target(), sd, ld));
            case Expr.Call c -> maxExcess(lowerExcess(c.func(), sd, ld), lowerExcess(c.arg(), sd, ld));
            case Expr.Pipe p ->
                maxExcess(
                        maxExcess(lowerExcess(p.self(), sd, ld), lowerExcess(p.func(), sd, ld)),
                        lowerExcess(p.arg(), sd, ld));
            case Expr.Bind b -> maxExcess(lowerExcess(b.base(), sd, ld), lowerExcess(b.value(), sd, ld));
            case Expr.Set s -> maxExcess(lowerExcess(s.base(), sd, ld), lowerExcess(s.value(), sd, ld));
            case Expr.Field f -> maxExcess(lowerExcess(f.base(), sd, ld), lowerExcess(f.key(), sd, ld));
            case Expr.Seq s -> {
                Opt<LowerExcess> m = Opt.none();
                for (var sub : s.exprs()) m = maxExcess(m, lowerExcess(sub, sd, ld));
                yield m;
            }
            case Expr.Tuple t -> {
                Opt<LowerExcess> m = Opt.none();
                for (var sub : t.elements()) m = maxExcess(m, lowerExcess(sub, sd, ld));
                yield m;
            }
            case Expr.Record r -> {
                Opt<LowerExcess> m = Opt.none();
                for (var entry : r.entries()) {
                    m = maxExcess(m, lowerExcess(entry.key(), sd, ld));
                    m = maxExcess(m, lowerExcess(entry.value(), sd, ld));
                }
                yield m;
            }
            case Expr.If i -> {
                Opt<LowerExcess> m = Opt.none();
                for (var branch : i.conditions()) {
                    m = maxExcess(m, lowerExcess(branch.condition(), sd, ld));
                    m = maxExcess(m, lowerExcess(branch.body(), sd, ld));
                }
                var el = i.else_();
                if (el.optIsSome()) {
                    m = maxExcess(m, lowerExcess(el.optUnwrap(), sd, ld));
                }
                yield m;
            }
            case Expr.OperatorBinary op ->
                maxExcess(lowerExcess(op.base(), sd, ld), lowerExcess(op.reference(), sd, ld));
            case Expr.OperatorUnary op -> lowerExcess(op.base(), sd, ld);
            case Expr.Loop lp -> lowerExcess(lp.body(), sd, ld);
            case Expr.Match m -> {
                var x = lowerExcess(m.base(), sd, ld);
                x = maxExcess(x, lowerExcess(m.elementKey(), sd, ld));
                for (var c : m.cases()) {
                    x = maxExcess(x, lowerExcess(c.condition(), sd, ld));
                    x = maxExcess(x, lowerExcess(c.body(), sd, ld));
                }
                var fb = m.fallback();
                if (fb.optIsSome()) {
                    x = maxExcess(x, lowerExcess(fb.optUnwrap(), sd, ld));
                }
                yield x;
            }
            case Expr.Try t -> {
                var m = lowerExcess(t.body(), sd, ld);
                var cc = t.catchClause();
                if (cc.optIsSome()) {
                    var c = cc.optUnwrap();
                    m = maxExcess(m, lowerExcess(c.bindingName(), sd, ld));
                    m = maxExcess(m, lowerExcess(c.exceptionType(), sd, ld));
                    m = maxExcess(m, lowerExcess(c.body(), sd, ld));
                }
                var fb = t.finallyBlock();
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
