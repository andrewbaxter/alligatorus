package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.DynException;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.dynamic.DynThrow;
import compilerxyz.main.langhelp.ParkRequested;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;

public final class EvalRoot {
    private EvalRoot() {}

    public static EResult<Object> invokeStatic(
            DefinitionSetClassLoader loader, QExprId loc, Method method, String what, Object... args) {
        MethodHandle handle;
        try {
            handle = MethodHandles.lookup().unreflect(method);
        } catch (IllegalAccessException e) {
            throw new AssertionError(what + ": emitted method " + method.getName() + " is not accessible", e);
        }
        try {
            return EResult.ok(handle.invokeWithArguments(args));
        } catch (DynPanic | DynException e) {
            DynThrow thrown = e;
            return switch (thrown) {
                case DynPanic dyn ->
                    EResult.err(locate(loader, loc, dyn.getStackTrace()), "panic: " + dyn.getMessage());
                case DynException dyn -> {
                    if (dyn.errors.optIsSome()) yield EResult.errs(dyn.errors.optUnwrap());
                    yield EResult.err(locate(loader, loc, dyn.getStackTrace()), "uncaught throw: " + dyn.getMessage());
                }
            };
        } catch (ParkRequested e) {
            throw e;
        } catch (Throwable e) {
            var trace = new StringBuilder("uncaught ").append(e);
            for (var frame : e.getStackTrace()) trace.append("\n    at ").append(frame);
            return EResult.err(locate(loader, loc, e.getStackTrace()), trace.toString());
        }
    }

    private static QExprId locate(DefinitionSetClassLoader loader, QExprId fallback, StackTraceElement[] frames) {
        for (var frame : frames) {
            var found = loader.locate(frame);
            if (found.optIsSome()) return found.optUnwrap();
        }
        return fallback;
    }
}
