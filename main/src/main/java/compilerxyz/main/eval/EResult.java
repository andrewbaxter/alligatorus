package compilerxyz.main.eval;

import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.TList;

public sealed interface EResult<T> permits EResult.Ok, EResult.Failed {
    record Ok<T>(@CodegenDescriptor T value) implements EResult<T> {}

    sealed interface Failed<T> extends EResult<T> permits EResult.Errs, EResult.Mixed {
        TList<ExprErr> failedErrors();

        <U> EResult<U> failedReerr();
    }

    record Errs<T>(@CodegenDescriptor TList<ExprErr> errors) implements Failed<T> {
        @Override
        public TList<ExprErr> failedErrors() {
            return errors;
        }

        @Override
        public <U> EResult<U> failedReerr() {
            return new Errs<>(errors);
        }
    }

    record Mixed<T>(
            @CodegenDescriptor T value, @CodegenDescriptor TList<ExprErr> errors) implements Failed<T> {
        @Override
        public TList<ExprErr> failedErrors() {
            return errors;
        }

        @Override
        public <U> EResult<U> failedReerr() {
            return new Errs<>(errors);
        }
    }

    @CodegenDescriptor
    static <T> EResult<T> ok(T value) {
        return new Ok<>(value);
    }

    @CodegenDescriptor
    static <T> EResult<T> err(QExprId loc, String message) {
        var errs = new TList<ExprErr>();
        errs.add(ExprErr.opaque(loc, message));
        return new Errs<>(errs);
    }

    @CodegenDescriptor
    static <T> EResult<T> errs(TList<ExprErr> errors) {
        if (errors.isEmpty()) throw new IllegalStateException("EResult.errs: an error result holds at least one error");
        return new Errs<>(errors);
    }

    static <T> EResult<T> mixed(T value, TList<ExprErr> errors) {
        if (errors.isEmpty()) throw new IllegalStateException("EResult.mixed: a mixed result holds at least one error");
        return new Mixed<>(value, errors);
    }

    static <T> EResult<TList<T>> collect(TList<EResult<T>> results) {
        var values = new TList<T>(results.size());
        var errs = new TList<ExprErr>();
        for (var r : results) {
            switch (r) {
                case Ok<T> result -> values.add(result.value());
                case Failed<T> result -> errs.addAll(result.failedErrors());
            }
        }
        if (!errs.isEmpty()) return errs(errs);
        return ok(values);
    }
}
