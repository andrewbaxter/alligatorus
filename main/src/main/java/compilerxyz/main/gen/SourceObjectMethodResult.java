package compilerxyz.main.gen;

import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.dynamic.DynRuntime;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.source_object.SourceDataMethodData;
import compilerxyz.main.eval.value.source_object.TypeSourceObjectDynamic;
import compilerxyz.prelude.annotations.BuiltinCallSite;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6348L)
public final class SourceObjectMethodResult {
    public final SourceDataMethodData method;

    private final TypeSourceObjectDynamic object;

    public SourceObjectMethodResult(SourceDataMethodData method, TypeSourceObjectDynamic object) {
        this.method = method;
        this.object = object;
    }

    @BuiltinEvalContext
    @BuiltinCallSite
    public void impl(
            EvalContext vx, QExprId site, Type arg, Opt<Type> ret, StagedExprCell implBody, Opt<Type> exceptionType) {
        this.object.set.requireOpen("implement the method " + this.method.key.constKeyToCanonical());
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
        this.method.metadataIdCell.clear();
        this.object.mutated(DynRuntime.freshUnique(vx, site));
    }
}
