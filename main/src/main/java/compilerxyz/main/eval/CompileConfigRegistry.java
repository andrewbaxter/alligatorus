package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.value.source_function.SourceFunctionData;
import compilerxyz.main.gen.SupplementInput;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public final class CompileConfigRegistry {
    public static final CompileConfigId ROOT = new CompileConfigId(0);

    private final TMap<CompileConfigId, CompileConfigEntry> entries = new TMap<>();

    public synchronized boolean compileConfigRegistryRegistered(CompileConfigId id) {
        return entries.getOpt(id).optIsSome();
    }

    public synchronized void compileConfigRegistryRegister(CompileConfigId id, CompileConfigEntry entry) {
        if (entries.getOpt(id).optIsSome()) {
            throw new IllegalStateException("compile config " + id.value() + " registered twice");
        }
        entries.put(id, entry);
    }

    private synchronized CompileConfigEntry entryOf(CompileConfigId id) {
        var found = entries.getOpt(id);
        if (found.optIsNone()) {
            throw new IllegalStateException("compile config " + id.value() + " has no registered entry");
        }
        return found.optUnwrap();
    }

    public static EResult<ImportRequest> importApply(ExprContext xx, QExprId loc, SourceSpecAbsolute abs) {
        return xx.vx.ix.gx.compileConfigRegistry.compileConfigRegistryImportApply(xx, loc, abs);
    }

    public EResult<ImportRequest> compileConfigRegistryImportApply(
            ExprContext xx, QExprId loc, SourceSpecAbsolute abs) {
        var state = xx.compileConfig;
        var current = ImportRequest.plain(abs);
        while (state.value() != ROOT.value()) {
            var entry = entryOf(state);
            switch (entry) {
                case CompileConfigEntry.ImportOverride compileConfigEntry -> {
                    var raw = invoke(
                            xx,
                            loc,
                            compileConfigEntry.set(),
                            compileConfigEntry.function(),
                            ImportRequest.class,
                            current,
                            "import override");
                    switch (raw) {
                        case EResult.Ok<Object> result ->
                            current = MustCast.mustCast(ImportRequest.class, result.value());
                        case EResult.Failed<Object> result -> {
                            return result.failedReerr();
                        }
                    }
                }
                case CompileConfigEntry.MetadataSupplementer compileConfigEntry -> {}
            }
            state = entry.compileConfigEntryParent();
        }
        return EResult.ok(current);
    }

    public boolean compileConfigRegistrySupplementerRegistered(CompileConfigId from, String key) {
        var state = from;
        while (state.value() != ROOT.value()) {
            var entry = entryOf(state);
            switch (entry) {
                case CompileConfigEntry.ImportOverride compileConfigEntry -> {}
                case CompileConfigEntry.MetadataSupplementer compileConfigEntry -> {
                    if (compileConfigEntry.supplementer().equals(key)) return true;
                }
            }
            state = entry.compileConfigEntryParent();
        }
        return false;
    }

    public EResult<TList<TraceEntry.Supplement>> compileConfigRegistrySupplement(
            ExprContext xx, QExprId loc, SupplementInput input) {
        var out = new TList<TraceEntry.Supplement>();
        var state = xx.compileConfig;
        while (state.value() != ROOT.value()) {
            var entry = entryOf(state);
            switch (entry) {
                case CompileConfigEntry.ImportOverride compileConfigEntry -> {}
                case CompileConfigEntry.MetadataSupplementer compileConfigEntry -> {
                    var raw = invoke(
                            xx,
                            loc,
                            compileConfigEntry.set(),
                            compileConfigEntry.function(),
                            SupplementInput.class,
                            input,
                            "metadata supplementer");
                    switch (raw) {
                        case EResult.Ok<Object> result ->
                            out.add(new TraceEntry.Supplement(
                                    compileConfigEntry.supplementer(),
                                    MustCast.mustCast(Artifact.class, result.value())));
                        case EResult.Failed<Object> result -> {
                            return result.failedReerr();
                        }
                    }
                }
            }
            state = entry.compileConfigEntryParent();
        }
        return EResult.ok(out);
    }

    private static EResult<Object> invoke(
            ExprContext xx,
            QExprId loc,
            DefinitionSet set,
            SourceFunctionData function,
            Class<?> argumentClass,
            Object argument,
            String what) {
        DefinitionSetClassLoader loader;
        switch (set.install(xx, loc)) {
            case EResult.Ok<DefinitionSetClassLoader> result -> loader = result.value();
            case EResult.Failed<DefinitionSetClassLoader> result -> {
                return result.failedReerr();
            }
        }
        var binaryName = function.compiledClass.optUnwrap().binaryName;
        Method method;
        try {
            method = Class.forName(binaryName, true, loader).getDeclaredMethod(function.jvmMethodName, argumentClass);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(what + " function " + binaryName + " failed to load", e);
        }
        try {
            return EResult.ok(method.invoke(null, argument));
        } catch (InvocationTargetException e) {
            return EvalRoot.thrownErrors(loader, loc, e, what);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(what + " invoke failed", e);
        }
    }
}
