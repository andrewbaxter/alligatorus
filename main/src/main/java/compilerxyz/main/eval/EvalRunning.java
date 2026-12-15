package compilerxyz.main.eval;

import compilerxyz.prelude.annotations.CodegenDescriptor;

public final class EvalRunning {
    private EvalRunning() {}

    @CodegenDescriptor
    public static EvalContext of(ExprContext xx) {
        return xx.vx.ix.gx.evalRunning();
    }
}
