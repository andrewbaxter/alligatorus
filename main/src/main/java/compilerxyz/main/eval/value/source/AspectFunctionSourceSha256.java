package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.AspectListConst;
import compilerxyz.main.gen.AspectNumericConst;
import compilerxyz.main.gen.GenAspectListConst;
import compilerxyz.main.gen.GenAspectNumericConst;
import compilerxyz.main.syntax.HashValue;
import compilerxyz.prelude.util.Opt;

public final class AspectFunctionSourceSha256 implements AspectFunction {
    public static final AspectFunctionSourceSha256 INSTANCE = new AspectFunctionSourceSha256();

    private AspectFunctionSourceSha256() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var valOpt = erb.mustEr(SourceSpecs.argValue(loc, argument, "source.sha256"));
        if (valOpt.optIsNone()) return erb.failed();
        var val = valOpt.optUnwrap();
        Opt.Some<AspectListConst> listSome;
        switch (GenAspectListConst.getMaybe(xx, val.valueType())) {
            case Opt.Some<AspectListConst> opt -> listSome = opt;
            case Opt.None<AspectListConst> opt -> {
                return EResult.err(loc, "source.sha256: expected a const list of bytes");
            }
        }
        var elementsOpt = erb.mustEr(listSome.value().aspectListConstElements(xx, loc, val));
        if (elementsOpt.optIsNone()) return erb.failed();
        var elements = elementsOpt.optUnwrap();
        var bytes = new byte[elements.size()];
        for (var i = 0; i < elements.size(); i++) {
            var elem = elements.get(i);
            Opt.Some<AspectNumericConst> byteSome;
            switch (GenAspectNumericConst.getMaybe(xx, elem.valueType())) {
                case Opt.Some<AspectNumericConst> opt -> byteSome = opt;
                case Opt.None<AspectNumericConst> opt -> {
                    erb.errPush("source.sha256: list element " + i + " is not a byte");
                    continue;
                }
            }
            if (byteSome.value().aspectNumericConstKind() != NumericKind.BYTE) {
                erb.errPush("source.sha256: list element " + i + " is not a byte");
                continue;
            }
            bytes[i] = byteSome.value().aspectNumericConstGet(elem).byteValue();
        }
        if (bytes.length != 32) erb.errPush("source.sha256: expected 32 bytes, got " + bytes.length);
        if (!erb.errors().isEmpty()) {
            return EResult.errs(erb.errors());
        }
        var concatOpt = erb.mustEr(Eval.codeConcat(xx, loc, self.code(), argument.code()));
        if (concatOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(
                concatOpt.optUnwrap(),
                EvalOutcome.ofValue(new ValueObjectConst(new TypeHash(), new HashValue.Sha256(bytes)))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
