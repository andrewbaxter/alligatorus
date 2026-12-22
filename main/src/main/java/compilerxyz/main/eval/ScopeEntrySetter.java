package compilerxyz.main.eval;

import compilerxyz.main.eval.dynamic.CompositeUnit;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.Opt;

public final class ScopeEntrySetter implements BindingSetter {
    private final ScopeLevel.Emission emission;

    public ScopeEntrySetter(ScopeLevel.Emission emission) {
        this.emission = emission;
    }

    @Override
    public Opt<Binding> bindingSetterGet(ExprContext xx, QExprId loc) {
        return switch (xx.scope.entryOfEmission(emission)) {
            case Opt.Some<ScopeLevel.Entry> opt -> Opt.some(opt.value().binding);
            case Opt.None<ScopeLevel.Entry> opt -> Opt.none();
        };
    }

    @Override
    public EResult<CompositeUnit> bindingSetterSet(
            ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
        var entryOpt = xx.scope.entryOfEmission(emission);
        if (entryOpt.optIsNone()) {
            return EResult.err(loc, "set: the binding is no longer in scope");
        }
        var entry = entryOpt.optUnwrap();
        entry.binding = newBinding;
        entry.state = xx.scope.vx.nextDropState();
        if (dropModified) {
            entry.dropState = xx.scope.vx.nextDropState();
        }
        return EResult.ok(new CompositeUnit());
    }
}
