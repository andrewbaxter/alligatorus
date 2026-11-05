package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ExprSubErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record BindingRecord(TOrderedMap<ConstKey, RecordScopeField> fields) implements Binding {
    @Override
    public CodeValue bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : fields.entrySet()) {
            parts.put(
                    entry.getKey(),
                    switch (entry.getValue()) {
                        case RecordScopeField.Scope s ->
                            EResult.ok(s.binding()
                                    .bindingUse(
                                            xx,
                                            loc,
                                            new BindingSetterRecordField(fields, entry.getKey(), setter),
                                            Code.none(loc)));
                        case RecordScopeField.Error e -> EResult.errs(e.errors());
                    });
        }
        return xx.target.targetRecord(xx, loc, code, parts);
    }

    @Override
    public Binding bindingFork() {
        var forked = new TOrderedMap<ConstKey, RecordScopeField>();
        for (var entry : fields.entrySet()) {
            forked.put(
                    entry.getKey(),
                    switch (entry.getValue()) {
                        case RecordScopeField.Scope s ->
                            new RecordScopeField.Scope(s.binding().bindingFork());
                        case RecordScopeField.Error e -> e;
                    });
        }
        return new BindingRecord(forked);
    }

    @Override
    public EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others) {
        for (var other : others) {
            if (!MustCast.mustCast(BindingRecord.class, other).fields.keySet().equals(fields.keySet())) {
                return EResult.err(loc, "cannot merge BindingRecord with different field keys across branches");
            }
        }
        var merged = new TOrderedMap<ConstKey, RecordScopeField>();
        var errors = new TList<ExprErr>();
        for (var entry : fields.entrySet()) {
            var key = entry.getKey();
            switch (entry.getValue()) {
                case RecordScopeField.Scope s -> {
                    var otherBindings = new TList<Binding>(others.size());
                    var sameShape = true;
                    for (var other : others) {
                        switch (MustCast.mustCast(BindingRecord.class, other)
                                .fields
                                .getOpt(key)
                                .optUnwrap()) {
                            case RecordScopeField.Scope os -> otherBindings.add(os.binding());
                            case RecordScopeField.Error os -> sameShape = false;
                        }
                    }
                    if (!sameShape) {
                        errors.add(new ExprErr(
                                loc,
                                TList.of(new ExprSubErr.Opaque("cannot merge BindingRecord: field " + key
                                        + " has a different variant across branches"))));
                        merged.put(key, s);
                        continue;
                    }
                    var mergedRes = s.binding().bindingMerge(xx, loc, otherBindings);
                    mergedRes.drainInto(errors);
                    merged.put(
                            key,
                            mergedRes.valueOpt().optIsSome()
                                    ? new RecordScopeField.Scope(
                                            mergedRes.valueOpt().optUnwrap())
                                    : s);
                }
                case RecordScopeField.Error e -> merged.put(key, e);
            }
        }
        if (!errors.isEmpty()) return EResult.errs(errors);
        return EResult.ok(new BindingRecord(merged));
    }

    @Override
    public EResult<Code> bindingDrop(ExprContext xx, QExprId loc) {
        return Binding.bindingDrop(xx, loc, this);
    }

    private record BindingSetterRecordField(
            TOrderedMap<ConstKey, RecordScopeField> fields, ConstKey key, BindingSetter parent)
            implements BindingSetter {
        @Override
        public boolean bindingSetterSet(ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
            var replaced = new TOrderedMap<ConstKey, RecordScopeField>();
            for (var entry : fields.entrySet()) {
                replaced.put(
                        entry.getKey(),
                        entry.getKey().equals(key) ? new RecordScopeField.Scope(newBinding) : entry.getValue());
            }
            return parent.bindingSetterSet(xx, loc, new BindingRecord(replaced), dropModified);
        }
    }
}
