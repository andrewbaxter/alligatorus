package compilerxyz.main.gen;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.binding.BindingSetterConsumed;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinFull(uniqueId = 2005L, scopeId = 3005)
@BuiltinPath("eval.binding")
public interface Binding {
    EResult<CodeValue> bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code);

    EResult<Opt<CodeValue>> bindingDrop(ExprContext xx, QExprId loc);

    static EResult<Opt<CodeValue>> bindingDrop(ExprContext xx, QExprId loc, Binding self) {
        var erb = new Erb(loc);
        var useCvOpt = erb.mustEr(self.bindingUse(xx, loc, new BindingSetterConsumed(), Code.none(loc)));
        if (useCvOpt.optIsNone()) return erb.failed();
        var useCv = useCvOpt.optUnwrap();
        var dropOpt = erb.mustEr(Eval.dropValue(xx, loc, useCv));
        if (dropOpt.optIsNone()) return erb.failed();
        var drop = dropOpt.optUnwrap();
        if (drop.optIsNone()) return EResult.ok(Opt.none());
        return switch (Eval.dropSeq(
                xx, loc, TList.of(new CodeValue(useCv.code(), EvalOutcome.NO_VALUE), drop.optUnwrap()))) {
            case EResult.Ok<CodeValue> result -> EResult.ok(Opt.some(result.value()));
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    Binding bindingFork();

    EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others);
}
