package compilerxyz.main.eval.value.argrecord;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TOrderedMap;

record BindingSetterArgumentField(ConstKey key, BindingSetter parent) implements BindingSetter {
    private Opt<ArgumentRecordBinding> record(ExprContext xx, QExprId loc) {
        return switch (parent.bindingSetterGet(xx, loc)) {
            case Opt.Some<Binding> some -> Opt.some((ArgumentRecordBinding) some.value());
            case Opt.None<Binding> none -> Opt.none();
        };
    }

    @Override
    public Opt<Binding> bindingSetterGet(ExprContext xx, QExprId loc) {
        return switch (record(xx, loc)) {
            case Opt.Some<ArgumentRecordBinding> some ->
                Opt.some(some.value().fields().getOpt(key).optUnwrap().binding());
            case Opt.None<ArgumentRecordBinding> none -> Opt.none();
        };
    }

    @Override
    public boolean bindingSetterSet(ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
        var recordOpt = record(xx, loc);
        if (recordOpt.optIsNone()) return false;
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
