package compilerxyz.main.eval.binding;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record BindingIteratorIndexed(BindingId baseSlot, BindingId indexSlot) implements Binding {
    @Override
    public EResult<CodeValue> bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
        throw new IllegalStateException(
                "BindingIteratorIndexed: loop list and index live in local slots, never resolved by name");
    }

    @Override
    public EResult<Opt<CodeValue>> bindingDrop(ExprContext xx, QExprId loc) {
        return EResult.ok(Opt.none());
    }

    @Override
    public Binding bindingFork() {
        return this;
    }

    @Override
    public EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others) {
        return EResult.ok(this);
    }
}
