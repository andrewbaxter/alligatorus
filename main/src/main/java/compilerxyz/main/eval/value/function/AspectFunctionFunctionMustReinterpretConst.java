package compilerxyz.main.eval.value.function;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionFunctionMustReinterpretConst(TypeFunctionMustReinterpretConst type)
        implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        TList<CodeValue> elements;
        switch (ReinterpretArgs.elements(xx, loc, "must_reinterpret", "(value, type)", argument)) {
            case EResult.Ok<TList<CodeValue>> result -> elements = result.value();
            case EResult.Failed<TList<CodeValue>> result -> {
                return result.failedReerr();
            }
        }
        ReinterpretArgs args;
        switch (ReinterpretArgs.parse(xx, loc, "must_reinterpret", elements.get(0), elements.get(1))) {
            case EResult.Ok<ReinterpretArgs> result -> args = result.value();
            case EResult.Failed<ReinterpretArgs> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var argumentAdd = b.addCode(loc, argument.code());
        if (argumentAdd.optIsSome()) return EResult.errs(argumentAdd.optUnwrap());
        var out = b.checkcast(args.targetJvmClass(), b.reg(args.value()));
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, args.targetType()));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
