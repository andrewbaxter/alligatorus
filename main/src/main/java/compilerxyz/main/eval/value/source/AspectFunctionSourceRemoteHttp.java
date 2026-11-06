package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.tuple.Tuple;
import compilerxyz.main.eval.value.tuple.TupleElement;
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
        if (val.valueType()
                        .typeAspect(xx, GenTrivialIdentityAspects.TUPLE_IDENTITY)
                        .optIsNone()
                || DynUtil.runtimeValue(val).optIsSome()) {
            return EResult.err(loc, "source.remote.http: expected a const tuple");
        }
        var tuple = MustCast.mustCast(Tuple.class, val);
        var elements = new TList<Value>(tuple.elements().size());
        for (var elem : tuple.elements()) {
            TupleElement.EvalRes er;
            switch (elem) {
                case TupleElement.EvalRes e -> er = e;
                case TupleElement.Dynamic d -> {
                    return EResult.err(loc, "source.remote.http: tuple element is not const");
                }
            }
            var res = er.result();
            if (res.hasErrors()) return res.reerr();
            var cv = res.requireValue("source.remote.http tuple element");
            Opt.Some<Value> some;
            switch (cv.value()) {
                case Opt.Some<Value> s -> some = s;
                case Opt.None<Value> n -> {
                    return EResult.err(loc, "source.remote.http: tuple element has no value");
                }
            }
            elements.add(some.value());
        }
        if (elements.size() != 2) {
            return EResult.err(loc, "source.remote.http: expected (url, hash), got " + elements.size() + " arguments");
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
