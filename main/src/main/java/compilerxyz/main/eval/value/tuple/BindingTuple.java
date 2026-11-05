package compilerxyz.main.eval.value.tuple;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ExprSubErr;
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
                        case TupleScopeField.Error e -> EResult.errs(e.errors());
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
                        case TupleScopeField.Error er -> er;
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
            switch (elements.get(i)) {
                case TupleScopeField.Scope s -> {
                    var otherBindings = new TList<Binding>(others.size());
                    var sameShape = true;
                    for (var other : others) {
                        switch (MustCast.mustCast(BindingTuple.class, other)
                                .elements
                                .get(i)) {
                            case TupleScopeField.Scope os -> otherBindings.add(os.binding());
                            case TupleScopeField.Error os -> sameShape = false;
                        }
                    }
                    if (!sameShape) {
                        errors.add(new ExprErr(
                                loc,
                                TList.of(new ExprSubErr.Opaque("cannot merge BindingTuple: element " + i
                                        + " has a different variant across branches"))));
                        merged.add(s);
                        continue;
                    }
                    var mergedRes = s.binding().bindingMerge(xx, loc, otherBindings);
                    mergedRes.drainInto(errors);
                    merged.add(
                            mergedRes.valueOpt().optIsSome()
                                    ? new TupleScopeField.Scope(
                                            mergedRes.valueOpt().optUnwrap())
                                    : s);
                }
                case TupleScopeField.Error e -> merged.add(e);
            }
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
