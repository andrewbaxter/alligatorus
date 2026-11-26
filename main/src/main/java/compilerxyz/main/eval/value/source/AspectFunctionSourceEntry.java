package compilerxyz.main.eval.value.source;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import java.nio.file.Path;

public final class AspectFunctionSourceEntry implements AspectFunction {
    public static final AspectFunctionSourceEntry INSTANCE = new AspectFunctionSourceEntry();

    private static final ConstKey KEY_SPEC = new ConstKey.Str("spec");
    private static final ConstKey KEY_SUBPATH = new ConstKey.Str("subpath");

    private AspectFunctionSourceEntry() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var argOpt = erb.mustEr(SourceSpecs.argValue(loc, argument, "source.entry"));
        if (argOpt.optIsNone()) return erb.failed();
        var arg = argOpt.optUnwrap();
        var recordOpt = GenAspectRecord.getMaybe(xx, arg.valueType());
        if (recordOpt.optIsNone()) {
            return EResult.err(
                    loc,
                    "source.entry: expected a record {spec, subpath}, got "
                            + arg.valueType().typeDesc());
        }
        var fields = recordOpt.optUnwrap().aspectRecordTakeFields(xx, loc, arg);
        for (var key : fields.keySet()) {
            if (!key.equals(KEY_SPEC) && !key.equals(KEY_SUBPATH)) {
                erb.errPush(
                        "source.entry: unexpected field " + key.constKeyToCanonical() + "; expected {spec, subpath}");
            }
        }
        var specField = fields.getOpt(KEY_SPEC);
        var subpathField = fields.getOpt(KEY_SUBPATH);
        if (specField.optIsNone()) erb.errPush("source.entry: missing field spec");
        if (subpathField.optIsNone()) erb.errPush("source.entry: missing field subpath");
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var specCvOpt = erb.mustEr(specField.optUnwrap());
        var subpathCvOpt = erb.mustEr(subpathField.optUnwrap());
        if (specCvOpt.optIsNone() || subpathCvOpt.optIsNone()) return erb.failed();
        var specValOpt = erb.mustEr(SourceSpecs.argValue(loc, specCvOpt.optUnwrap(), "source.entry spec"));
        var subpathValOpt = erb.mustEr(SourceSpecs.argValue(loc, subpathCvOpt.optUnwrap(), "source.entry subpath"));
        if (specValOpt.optIsNone() || subpathValOpt.optIsNone()) return erb.failed();
        var specOpt = erb.mustEr(SourceSpecs.constSpec(xx, loc, specValOpt.optUnwrap(), "source.entry spec"));
        var subpathOpt =
                erb.mustEr(SourceSpecs.constString(xx, loc, subpathValOpt.optUnwrap(), "source.entry subpath"));
        if (specOpt.optIsNone() || subpathOpt.optIsNone()) return erb.failed();
        var subpath = subpathOpt.optUnwrap();
        SourceSpecAbsolute abs;
        switch (specOpt.optUnwrap()) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute ->
                abs = new SourceSpecAbsolute.Local(
                        Path.of(sourceSpecAbsolute.path(), subpath).toString());
            case SourceSpecAbsolute.Remote sourceSpecAbsolute ->
                abs = new SourceSpecAbsolute.Remote(
                        sourceSpecAbsolute.origin(),
                        sourceSpecAbsolute.subpath().isEmpty()
                                ? subpath
                                : sourceSpecAbsolute.subpath() + "/" + subpath);
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {
                return EResult.err(loc, "source.entry: a virtual spec has no entries");
            }
        }
        var concatOpt = erb.mustEr(Eval.codeConcat(xx, loc, self.code(), argument.code()));
        if (concatOpt.optIsNone()) return erb.failed();
        return EResult.ok(new CodeValue(concatOpt.optUnwrap(), EvalOutcome.ofValue(SourceSpecs.spec(abs))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
