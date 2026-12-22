package compilerxyz.main.gen;

import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.eval.expr.StagedExprCell;
import compilerxyz.main.eval.value.empty.ValueEmpty;
import compilerxyz.main.eval.value.source_function.TypeSourceFunctionConst;
import compilerxyz.prelude.annotations.BuiltinEvalContext;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6344L)
@BuiltinPath("types.definition_function")
public final class SourceFuncResult {
    private final TypeSourceFunctionConst function;

    public final Value func;

    public SourceFuncResult(TypeSourceFunctionConst func) {
        this.function = func;
        this.func = new ValueEmpty(func);
    }

    public Type funcType() {
        return function;
    }

    @BuiltinEvalContext
    public void impl(
            EvalContext vx,
            Type arg,
            Opt<Type> ret,
            StagedExprCell implBody,
            Opt<Type> exceptionType,
            Opt<String> description) {
        var data = this.function.data();
        data.set.requireOpen("implement the function '" + data.name.optUnwrapOr("(unnamed)") + "'");
        DefinitionSetBuilder.requireArgBindable(
                DefinitionSetBuilder.builderContext(vx), arg, "Function '" + data.name.optUnwrapOr("(unnamed)") + "'");
        if (data.argType.optIsSome()) {
            throw new DynPanic("Function already has an arg type");
        }
        data.argType = Opt.some(arg);
        if (data.retType.optIsSome()) {
            throw new DynPanic("Function already has a ret type");
        }
        data.retType = ret;
        data.metadataIdCell.clear();
        if (data.implExpr.optIsSome()) {
            throw new DynPanic("Function already has an implementation");
        }
        data.implExpr = Opt.some((Value) implBody.value());
        data.exceptionType = exceptionType;
        data.description = description;
    }
}
