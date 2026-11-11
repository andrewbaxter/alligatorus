package compilerxyz.main.eval;

import compilerxyz.prelude.annotations.CodegenDescriptor;
import compilerxyz.prelude.util.Assert;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public sealed interface EResult<T> permits EResult.Ok, EResult.Failed {
    record Ok<T>(@CodegenDescriptor T value) implements EResult<T> {
        @Override
        public Opt<T> valueOpt() {
            return Opt.some(value);
        }

        @Override
        public T requireValue(String context) {
            return value;
        }

        @Override
        public Opt<TList<ExprErr>> errorsOpt() {
            return Opt.none();
        }

        @Override
        public boolean hasErrors() {
            return false;
        }

        @Override
        public void drainInto(TList<ExprErr> sink) {}

        @Override
        public <U> EResult<U> reerr() {
            throw new IllegalStateException("EResult::reerr of an ok result");
        }
    }

    sealed interface Failed<T> extends EResult<T> permits EResult.Errs, EResult.Mixed {
        TList<ExprErr> failedErrors();

        <U> EResult<U> failedReerr();
    }

    record Errs<T>(@CodegenDescriptor TList<ExprErr> errors) implements Failed<T> {
        public Errs {
            if (errors.isEmpty())
                throw new IllegalStateException("EResult.Errs: an error result holds at least one error");
        }

        @Override
        public TList<ExprErr> failedErrors() {
            return errors;
        }

        @Override
        public <U> EResult<U> failedReerr() {
            return new Errs<>(errors);
        }

        @Override
        public Opt<T> valueOpt() {
            return Opt.none();
        }

        @Override
        public T requireValue(String context) {
            throw new IllegalStateException(context + " returned errors: " + errors);
        }

        @Override
        public Opt<TList<ExprErr>> errorsOpt() {
            return Opt.some(errors);
        }

        @Override
        public boolean hasErrors() {
            return true;
        }

        @Override
        public void drainInto(TList<ExprErr> sink) {
            EResult.drainErrors(errors, sink);
        }

        @Override
        public <U> EResult<U> reerr() {
            return failedReerr();
        }
    }

    record Mixed<T>(@CodegenDescriptor T value, @CodegenDescriptor TList<ExprErr> errors) implements Failed<T> {
        public Mixed {
            if (errors.isEmpty())
                throw new IllegalStateException("EResult.Mixed: a mixed result holds at least one error");
        }

        @Override
        public TList<ExprErr> failedErrors() {
            return errors;
        }

        @Override
        public <U> EResult<U> failedReerr() {
            return new Errs<>(errors);
        }

        @Override
        public Opt<T> valueOpt() {
            return Opt.some(value);
        }

        @Override
        public T requireValue(String context) {
            return value;
        }

        @Override
        public Opt<TList<ExprErr>> errorsOpt() {
            return Opt.some(errors);
        }

        @Override
        public boolean hasErrors() {
            return true;
        }

        @Override
        public void drainInto(TList<ExprErr> sink) {
            EResult.drainErrors(errors, sink);
        }

        @Override
        public <U> EResult<U> reerr() {
            return failedReerr();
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
        return new Errs<>(errors);
    }

    static <T> EResult<T> mixed(T value, TList<ExprErr> errors) {
        return new Mixed<>(value, errors);
    }

    static <T> EResult<TList<T>> collect(TList<EResult<T>> results) {
        var values = new TList<T>(results.size());
        var errs = new TList<ExprErr>();
        for (var r : results) {
            switch (r) {
                case Ok<T> ok -> values.add(ok.value());
                case Failed<T> failed -> errs.addAll(failed.failedErrors());
            }
        }
        if (!errs.isEmpty()) return errs(errs);
        return ok(values);
    }

    static <T> EResult<T> errsOf(EResult<?>... results) {
        var errs = new TList<ExprErr>();
        for (var r : results) {
            switch (r) {
                case Ok<?> ok -> {}
                case Failed<?> failed -> errs.addAll(failed.failedErrors());
            }
        }
        return new Errs<>(errs);
    }

    private static void drainErrors(TList<ExprErr> errors, TList<ExprErr> sink) {
        Assert.notSame(
                errors,
                sink,
                "EResult.drainInto: sink is this result's own error list; the caller aliased an"
                        + " error accumulator into a result it then drained back into the same accumulator");
        sink.addAll(errors);
    }

    Opt<T> valueOpt();

    T requireValue(String context);

    Opt<TList<ExprErr>> errorsOpt();

    boolean hasErrors();

    void drainInto(TList<ExprErr> sink);

    <U> EResult<U> reerr();
}
