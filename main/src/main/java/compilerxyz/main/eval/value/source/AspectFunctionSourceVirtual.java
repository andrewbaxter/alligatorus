package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;

public final class AspectFunctionSourceVirtual implements AspectFunction {
    public static final AspectFunctionSourceVirtual INSTANCE = new AspectFunctionSourceVirtual();

    private AspectFunctionSourceVirtual() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var argOpt = erb.mustEr(SourceSpecs.argValue(loc, argument, "source.virtual"));
        if (argOpt.optIsNone()) return erb.failed();
        var nameOpt = erb.mustEr(SourceSpecs.constString(xx, loc, argOpt.optUnwrap(), "source.virtual"));
        var concatOpt = erb.mustEr(Eval.codeConcat(xx, loc, self.code(), argument.code()));
        if (nameOpt.optIsNone() || concatOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(
                concatOpt.optUnwrap(),
                EvalOutcome.ofValue(SourceSpecs.spec(new SourceSpecAbsolute.Virtual(nameOpt.optUnwrap())))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
