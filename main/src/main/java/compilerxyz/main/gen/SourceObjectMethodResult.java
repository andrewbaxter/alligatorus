package compilerxyz.main.gen;

import compilerxyz.main.eval.DefinitionSet;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.source_object.SourceDataMethodData;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6348L)
public final class SourceObjectMethodResult {
    public final SourceDataMethodData method;

    private final DefinitionSet set;

    public SourceObjectMethodResult(SourceDataMethodData method, DefinitionSet set) {
        this.method = method;
        this.set = set;
    }

    @BuiltinEvalContext
    public void impl(EvalContext vx, Type arg, Opt<Type> ret, StagedExprCell implBody, Opt<Type> exceptionType) {
        this.set.requireOpen("implement the method " + this.method.key.constKeyToCanonical());
        DefinitionSetBuilder.requireArgBindable(
                DefinitionSetBuilder.builderContext(vx), arg, "Method " + this.method.key.constKeyToCanonical() + "");
        if (this.method.argType.optIsSome()) {
            throw new DynPanic("Method already has an arg type");
        }
        this.method.argType = Opt.some(arg);
        if (this.method.retType.optIsSome()) {
            throw new DynPanic("Method already has a ret type");
        }
        this.method.retType = ret;
        if (this.method.implExpr.optIsSome()) {
            throw new DynPanic("Method already has an implementation");
        }
        this.method.implExpr = Opt.some((Value) implBody.value());
        this.method.exceptionType = exceptionType;
    }
}
