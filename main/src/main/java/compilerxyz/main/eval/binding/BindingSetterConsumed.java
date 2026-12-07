package compilerxyz.main.eval.binding;

import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeUnit;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.Opt;

public record BindingSetterConsumed() implements BindingSetter {
    @Override
    public Opt<Binding> bindingSetterGet(ExprContext xx, QExprId loc) {
        return Opt.none();
    }

    @Override
    public EResult<CompositeUnit> bindingSetterSet(
            ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
        return EResult.err(loc, "set: the binding was consumed");
    }
}
