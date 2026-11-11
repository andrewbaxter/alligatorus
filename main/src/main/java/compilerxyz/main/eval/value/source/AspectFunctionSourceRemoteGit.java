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
        var argRes = SourceSpecs.argValue(loc, argument, "source.remote.git");
        if (argRes.hasErrors()) return argRes.reerr();
        var val = argRes.requireValue("source.remote.git arg");
        var partsRes = Eval.recordParts(xx, loc, val, 2, "source.remote.git (url, commit)");
        if (partsRes.hasErrors()) return partsRes.reerr();
        var erb = new Erb(loc);
        var parts = partsRes.requireValue("source.remote.git parts");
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
        var concatRes = Eval.codeConcat(xx, loc, self.code(), argument.code());
        if (concatRes.hasErrors()) return concatRes.reerr();
        return EResult.ok(new CodeValue(
                concatRes.requireValue("concat"),
                EvalOutcome.ofValue(SourceSpecs.spec(new SourceSpecAbsolute.Remote(remote, "")))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
