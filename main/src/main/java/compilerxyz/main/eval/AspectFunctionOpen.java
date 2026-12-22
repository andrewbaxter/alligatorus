package compilerxyz.main.eval;

import compilerxyz.main.eval.builtin.FileHandle;
import compilerxyz.main.eval.value.source.SourceSpecs;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenFileHandle;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;

public final class AspectFunctionOpen implements AspectFunction {
    public static final AspectFunctionOpen INSTANCE = new AspectFunctionOpen();

    private AspectFunctionOpen() {}

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        var argOpt = erb.mustEr(SourceSpecs.argValue(loc, argument, "open"));
        if (argOpt.optIsNone()) return erb.failed();
        var specOpt = erb.mustEr(SourceSpecs.constSpec(xx, loc, argOpt.optUnwrap(), "open"));
        if (specOpt.optIsNone()) return erb.failed();
        var spec = specOpt.optUnwrap();
        var requestOpt = erb.mustEr(CompileConfigRegistry.importApply(xx, loc, spec));
        if (requestOpt.optIsNone()) return erb.failed();
        var request = requestOpt.optUnwrap();
        var ix = xx.vx.ix;
        var abs = request.spec();
        ix.fetchNote(abs);
        FileHandle handle;
        switch (ix.gx.sources.sourcesGetData(request)) {
            case Result.Ok<Sources.SourceData, String> result -> {
                var data = result.value();
                if (data.local().optIsSome()) ix.localDataAdd(data.local().optUnwrap());
                handle = new FileHandle(data.bytes());
            }
            case Result.Err<Sources.SourceData, String> result -> {
                ImportRun.localUnresolvedNote(ix, abs);
                return EResult.err(loc, "open of " + abs.sourceSpecAbsoluteSpecKey() + " failed: " + result.error());
            }
        }
        var liftOpt = erb.mustEr(GenAspectLift.get(xx, loc, GenFileHandle.dynamicType()));
        if (liftOpt.optIsNone()) return erb.failed();
        var valueOpt = erb.mustEr(liftOpt.optUnwrap().aspectLiftLift(xx, loc, handle));
        if (valueOpt.optIsNone()) return erb.failed();
        var concatOpt = erb.mustEr(Eval.codeConcat(xx, loc, self.code(), argument.code()));
        if (concatOpt.optIsNone()) return erb.failed();
        var constant = new CodeValue(concatOpt.optUnwrap(), EvalOutcome.ofValue(valueOpt.optUnwrap()));
        return Eval.typecheckConvert(xx, loc, GenFileHandle.dynamicType(), constant);
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
