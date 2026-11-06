package compilerxyz.main.eval.value.tuple;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record BindingTuple(TList<TupleScopeField> elements) implements Binding {
    @Override
    public CodeValue bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
        var parts = new TList<EResult<CodeValue>>(elements.size());
        for (int i = 0; i < elements.size(); i++) {
            parts.add(
                    switch (elements.get(i)) {
                        case TupleScopeField.Scope s ->
                            EResult.ok(s.binding()
                                    .bindingUse(
                                            xx,
                                            loc,
                                            new BindingSetterTupleElement(elements, i, setter),
                                            Code.none(loc)));
                    });
        }
        return xx.target.targetTuple(xx, loc, code, parts);
    }

    @Override
    public Binding bindingFork() {
        var forked = new TList<TupleScopeField>(elements.size());
        for (var e : elements) {
            forked.add(
                    switch (e) {
                        case TupleScopeField.Scope s ->
                            new TupleScopeField.Scope(s.binding().bindingFork());
                    });
        }
        return new BindingTuple(forked);
    }

    @Override
    public EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others) {
        for (var other : others) {
            if (MustCast.mustCast(BindingTuple.class, other).elements.size() != elements.size()) {
                return EResult.err(loc, "cannot merge BindingTuple with different sizes across branches");
            }
        }
        var merged = new TList<TupleScopeField>(elements.size());
        var errors = new TList<ExprErr>();
        for (int i = 0; i < elements.size(); i++) {
            var s = MustCast.mustCast(TupleScopeField.Scope.class, elements.get(i));
            var otherBindings = new TList<Binding>(others.size());
            for (var other : others) {
                otherBindings.add(MustCast.mustCast(
                                TupleScopeField.Scope.class,
                                MustCast.mustCast(BindingTuple.class, other)
                                        .elements
                                        .get(i))
                        .binding());
            }
            var mergedRes = s.binding().bindingMerge(xx, loc, otherBindings);
            mergedRes.drainInto(errors);
            merged.add(
                    mergedRes.valueOpt().optIsSome()
                            ? new TupleScopeField.Scope(mergedRes.valueOpt().optUnwrap())
                            : s);
        }
        if (!errors.isEmpty()) return EResult.errs(errors);
        return EResult.ok(new BindingTuple(merged));
    }

    @Override
    public EResult<Code> bindingDrop(ExprContext xx, QExprId loc) {
        return Binding.bindingDrop(xx, loc, this);
    }

    private record BindingSetterTupleElement(TList<TupleScopeField> elements, int index, BindingSetter parent)
            implements BindingSetter {
        @Override
        public boolean bindingSetterSet(ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
            var replaced = new TList<TupleScopeField>(elements.size());
            for (int i = 0; i < elements.size(); i++) {
                replaced.add(i == index ? new TupleScopeField.Scope(newBinding) : elements.get(i));
            }
            return parent.bindingSetterSet(xx, loc, new BindingTuple(replaced), dropModified);
        }
    }
}
