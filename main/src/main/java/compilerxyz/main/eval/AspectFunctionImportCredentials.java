package compilerxyz.main.eval;

import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.eval.value.record.Record;
import compilerxyz.main.eval.value.record.RecordField;
import compilerxyz.main.eval.value.source.SourceSpecs;
import compilerxyz.main.eval.value.string.TypeStringConst;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;

public final class AspectFunctionImportCredentials implements AspectFunction {
    public static final AspectFunctionImportCredentials INSTANCE = new AspectFunctionImportCredentials();

    private AspectFunctionImportCredentials() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var argOpt = erb.mustEr(SourceSpecs.argValue(loc, argument, "import_credentials"));
        if (argOpt.optIsNone()) return erb.failed();
        if (!Eval.recordIsEmpty(xx, argOpt.optUnwrap().valueType())) {
            return EResult.err(loc, "import_credentials: expected the empty tuple () as argument");
        }
        var credentials = xx.vx.ix.gx.importCredentials;
        var refused = credentials.importCredentialsRefused(xx.vx.ix.currentSpec);
        if (refused.optIsSome()) return EResult.err(loc, "import_credentials: " + refused.optUnwrap());
        var fields = new TOrderedMap<ConstKey, RecordField>();
        for (var entry : credentials.values().entrySet()) {
            fields.put(
                    new ConstKey.Str(entry.getKey()),
                    new RecordField.EvalRes(EResult.ok(new CodeValue(
                            Code.none(loc),
                            EvalOutcome.ofValue(new ValueObjectConst(new TypeStringConst(), entry.getValue()))))));
        }
        var concatOpt = erb.mustEr(Eval.codeConcat(xx, loc, self.code(), argument.code()));
        if (concatOpt.optIsNone()) return erb.failed();
        return EResult.ok(
                new CodeValue(concatOpt.optUnwrap(), EvalOutcome.ofValue(new Record(IOrderedMap.from(fields)))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
