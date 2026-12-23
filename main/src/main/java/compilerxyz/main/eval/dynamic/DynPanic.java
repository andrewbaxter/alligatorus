package compilerxyz.main.eval.dynamic;

public final class DynPanic extends RuntimeException implements DynThrow {
    public DynPanic(String message) {
        super(message);
    }
}
