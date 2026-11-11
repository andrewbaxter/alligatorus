package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.syntax.HashValue;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionSourceRemoteHttp(TypeSourceRemoteHttp type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var argRes = SourceSpecs.argValue(loc, argument, "source.remote.http");
        if (argRes.hasErrors()) return argRes.reerr();
        var val = argRes.requireValue("source.remote.http arg");
        var partsRes = Eval.recordParts(xx, loc, val, 2, "source.remote.http (url, hash)");
        if (partsRes.hasErrors()) return partsRes.reerr();
        var erb = new Erb(loc);
        var parts = partsRes.requireValue("source.remote.http parts");
        for (var part : parts) {
            if (part.value().optIsNone()) erb.errPush("source.remote.http: tuple element has no value");
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var urlRes = SourceSpecs.constString(xx, loc, parts.get(0).value().optUnwrap(), "source.remote.http url");
        var urlOpt = erb.mustEr(urlRes);
        var hashValue = parts.get(1).value().optUnwrap();
        if (hashValue
                .valueType()
                .typeAspect(xx, GenTrivialIdentityAspects.TYPE_HASH_IDENTITY)
                .optIsNone()) {
            erb.errPush("source.remote.http hash: expected a hash value");
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var hv = MustCast.mustCast(
                HashValue.class,
                MustCast.mustCast(ValueObjectConst.class, hashValue).data());
        var remote = new RemoteOrigin.Http(urlOpt.optUnwrap(), hv);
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
