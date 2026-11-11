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
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionSourceRemoteGit(TypeSourceRemoteGit type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var argOpt = erb.mustEr(SourceSpecs.argValue(loc, argument, "source.remote.git"));
        if (argOpt.optIsNone()) return erb.failed();
        var partsOpt = erb.mustEr(Eval.recordParts(xx, loc, argOpt.optUnwrap(), 2, "source.remote.git (url, commit)"));
        if (partsOpt.optIsNone()) return erb.failed();
        var parts = partsOpt.optUnwrap();
        for (var part : parts) {
            if (part.value().optIsNone()) erb.errPush("source.remote.git: tuple element has no value");
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var urlOpt =
                erb.mustEr(SourceSpecs.constString(xx, loc, parts.get(0).value().optUnwrap(), "source.remote.git url"));
        var commitOpt = erb.mustEr(
                SourceSpecs.constString(xx, loc, parts.get(1).value().optUnwrap(), "source.remote.git commit"));
        if (commitOpt.optIsSome()
                && !RemoteOrigin.Git.COMMIT.matcher(commitOpt.optUnwrap()).matches()) {
            erb.errPush(
                    "source.remote.git: commit must be a full 40-digit hex object id, got " + commitOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var remote = new RemoteOrigin.Git(urlOpt.optUnwrap(), commitOpt.optUnwrap());
        var concatOpt = erb.mustEr(Eval.codeConcat(xx, loc, self.code(), argument.code()));
        if (concatOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(
                concatOpt.optUnwrap(),
                EvalOutcome.ofValue(SourceSpecs.spec(new SourceSpecAbsolute.Remote(remote, "")))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
