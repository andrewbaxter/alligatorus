package compilerxyz.main.langhelp;

import compilerxyz.main.eval.CompileId;

public final class ParkRequested extends RuntimeException {
    private final CompileId waiting;

    public ParkRequested(CompileId waiting) {
        super("waiting for compile " + waiting.compileConfig().value() + "/"
                + waiting.source().value());
        this.waiting = waiting;
    }

    public CompileId parkRequestedWaiting() {
        return waiting;
    }
}
