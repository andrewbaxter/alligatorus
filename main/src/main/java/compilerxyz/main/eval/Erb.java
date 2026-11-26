package compilerxyz.main.eval;

import compilerxyz.prelude.util.Assert;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;

public final class Erb {
    private final TList<ExprErr> errors;
    private final QExprId loc;

    public Erb(QExprId loc) {
        this.loc = loc;
        this.errors = new TList<>();
    }

    public TList<ExprErr> errors() {
        return errors;
    }

    public void errPush(String message) {
        errors.add(ExprErr.opaque(loc, message));
    }

    public <T> Opt<T> mustEr(EResult<T> r) {
        return switch (r) {
            case EResult.Ok<T> result -> Opt.some(result.value());
            case EResult.Failed<T> result -> {
                addFailed(result);
                yield Opt.none();
            }
        };
    }

    public <T> Opt<T> mustErKeep(EResult<T> r) {
        return switch (r) {
            case EResult.Ok<T> result -> Opt.some(result.value());
            case EResult.Errs<T> result -> {
                addFailed(result);
                yield Opt.none();
            }
            case EResult.Mixed<T> result -> {
                addFailed(result);
                yield Opt.some(result.value());
            }
        };
    }

    public void mustDrain(EResult<?> r) {
        switch (r) {
            case EResult.Ok<?> result -> {}
            case EResult.Failed<?> result -> addFailed(result);
        }
    }

    public <T> EResult<T> result(T value) {
        if (errors.isEmpty()) return EResult.ok(value);
        return EResult.mixed(value, errors);
    }

    public <T> EResult<T> failed() {
        return EResult.errs(errors);
    }

    private void addFailed(EResult.Failed<?> failed) {
        Assert.notSame(
                failed.failedErrors(),
                errors,
                "Erb: the result's own error list is this accumulator; the caller aliased the accumulator into a result"
                        + " it then drained back into it");
        errors.addAll(failed.failedErrors());
    }

    public boolean mustMerge(Opt<TList<ExprErr>> mergeErrors) {
        if (mergeErrors.optIsNone()) return true;
        errors.addAll(mergeErrors.optUnwrap());
        return false;
    }

    public Opt<CodeValue> mustErCv(EResult<CodeValue> r) {
        var cvOpt = mustEr(r);
        if (cvOpt.optIsSome() && cvOpt.optUnwrap().value().optIsNone()) {
            errPush("Expression yields no value (a statement, a block falling through without a return, or one"
                    + " never falling through: throw/panic); not valid in this position");
            return Opt.none();
        }
        return cvOpt;
    }

    public Opt<CodeValue> mustCv(ExprContext xx, EResult<EvalRes> r) {
        var resOpt = mustEr(r);
        if (resOpt.optIsNone()) return Opt.none();
        var res = resOpt.optUnwrap();
        xx.scope.adopt(res.scope());
        if (res.cv().value().optIsNone()) {
            errPush("Expression yields no value (a statement, a block falling through without a return, or one"
                    + " never falling through: throw/panic); not valid in this position");
            return Opt.none();
        }
        return Opt.some(res.cv());
    }

    public <T> Opt<T> mustRes(Result<T, String> r) {
        return switch (r) {
            case Result.Ok<T, String> result -> Opt.some(result.value());
            case Result.Err<T, String> result -> {
                errPush(result.error());
                yield Opt.none();
            }
        };
    }
}
