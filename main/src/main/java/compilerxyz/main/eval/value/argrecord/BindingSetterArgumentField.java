package compilerxyz.main.eval.value.argrecord;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeUnit;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;

record BindingSetterArgumentField(ConstKey key, BindingSetter parent) implements BindingSetter {
    private Opt<ArgumentRecordBinding> record(ExprContext xx, QExprId loc) {
        return switch (parent.bindingSetterGet(xx, loc)) {
            case Opt.Some<Binding> opt -> Opt.some((ArgumentRecordBinding) opt.value());
            case Opt.None<Binding> opt -> Opt.none();
        };
    }

    @Override
    public Opt<Binding> bindingSetterGet(ExprContext xx, QExprId loc) {
        return switch (record(xx, loc)) {
            case Opt.Some<ArgumentRecordBinding> opt ->
                Opt.some(opt.value().fields().getOpt(key).optUnwrap().binding());
            case Opt.None<ArgumentRecordBinding> opt -> Opt.none();
        };
    }

    @Override
    public EResult<CompositeUnit> bindingSetterSet(
            ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
        var recordOpt = record(xx, loc);
        if (recordOpt.optIsNone()) return EResult.err(loc, "set: the argument record is no longer in scope");
        var fields = recordOpt.optUnwrap().fields();
        var replaced = new TOrderedMap<ConstKey, ArgumentEntry>();
        for (var entry : fields.entrySet()) {
            replaced.put(
                    entry.getKey(),
                    entry.getKey().equals(key)
                            ? new ArgumentEntry(newBinding, entry.getValue().type())
                            : entry.getValue());
        }
        return parent.bindingSetterSet(xx, loc, new ArgumentRecordBinding(replaced), dropModified);
    }
}
