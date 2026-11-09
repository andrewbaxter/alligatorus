package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.syntax.HashValue;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionSourceRemoteHttp(TypeSourceRemoteHttp type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var argRes = SourceSpecs.argValue(loc, argument, "source.remote.http");
        if (argRes.hasErrors()) return argRes.reerr();
        var val = argRes.requireValue("source.remote.http arg");
        var partsRes = Eval.recordParts(xx, loc, val, 2, "source.remote.http (url, hash)");
        if (partsRes.hasErrors()) return partsRes.reerr();
        var elements = new TList<Value>(2);
        for (var part : partsRes.requireValue("source.remote.http parts")) {
            if (part.value().optIsNone()) {
                return EResult.err(loc, "source.remote.http: tuple element has no value");
            }
            elements.add(part.value().optUnwrap());
        }
        var urlRes = SourceSpecs.constString(xx, loc, elements.get(0), "source.remote.http url");
        if (urlRes.hasErrors()) return urlRes.reerr();
        var hashValue = elements.get(1);
        if (hashValue
                .valueType()
                .typeAspect(xx, GenTrivialIdentityAspects.TYPE_HASH_IDENTITY)
                .optIsNone()) {
            return EResult.err(loc, "source.remote.http hash: expected a hash value");
        }
        var hv = MustCast.mustCast(
                HashValue.class,
                MustCast.mustCast(ValueObjectConst.class, hashValue).data());
        var remote = new RemoteOrigin.Http(urlRes.requireValue("source.remote.http url"), hv);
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
