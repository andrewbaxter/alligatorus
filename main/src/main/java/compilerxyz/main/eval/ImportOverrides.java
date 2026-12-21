package compilerxyz.main.eval;

import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TMap;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public final class ImportOverrides {
    public static final CompileConfigId ROOT = new CompileConfigId(0);

    private final TMap<CompileConfigId, ImportOverride> overrides = new TMap<>();

    public synchronized boolean importOverridesRegistered(CompileConfigId id) {
        return overrides.getOpt(id).optIsSome();
    }

    public synchronized void importOverridesRegister(CompileConfigId id, ImportOverride override) {
        if (overrides.getOpt(id).optIsSome()) {
            throw new IllegalStateException("compile config " + id.value() + " registered twice");
        }
        overrides.put(id, override);
    }

    public static EResult<ImportRequest> apply(ExprContext xx, QExprId loc, SourceSpecAbsolute abs) {
        return xx.vx.ix.gx.importOverrides.importOverridesApply(xx, loc, abs);
    }

    public EResult<ImportRequest> importOverridesApply(ExprContext xx, QExprId loc, SourceSpecAbsolute abs) {
        var state = xx.compileConfig;
        var current = ImportRequest.plain(abs);
        while (state.value() != ROOT.value()) {
            ImportOverride override;
            synchronized (this) {
                var found = overrides.getOpt(state);
                if (found.optIsNone()) {
                    throw new IllegalStateException("compile config " + state.value() + " has no registered override");
                }
                override = found.optUnwrap();
            }
            DefinitionSetClassLoader loader;
            switch (override.set().install(xx, loc)) {
                case EResult.Ok<DefinitionSetClassLoader> result -> loader = result.value();
                case EResult.Failed<DefinitionSetClassLoader> result -> {
                    return result.failedReerr();
                }
            }
            var function = override.function();
            var binaryName = function.compiledClass.optUnwrap().binaryName;
            Method method;
            try {
                method = Class.forName(binaryName, true, loader)
                        .getDeclaredMethod(function.jvmMethodName, ImportRequest.class);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("import override function " + binaryName + " failed to load", e);
            }
            Object raw;
            try {
                raw = method.invoke(null, current);
            } catch (InvocationTargetException e) {
                return EvalRoot.thrownErrors(loader, loc, e, "import override");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("import override invoke failed", e);
            }
            current = MustCast.mustCast(ImportRequest.class, raw);
            state = override.parent();
        }
        return EResult.ok(current);
    }
}
