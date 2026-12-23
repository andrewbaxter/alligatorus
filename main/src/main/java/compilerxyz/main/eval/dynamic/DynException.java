package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public final class DynException extends RuntimeException implements DynThrow {
    public final Object payload;
    public final Opt<TList<ExprErr>> errors;

    public DynException(Object payload) {
        super(payload == null ? "null" : payload.toString());
        this.payload = payload;
        this.errors = Opt.none();
    }

    public DynException(TList<ExprErr> errors) {
        super(errors.toString());
        this.payload = errors;
        this.errors = Opt.some(errors);
    }
}
