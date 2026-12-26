package compilerxyz.main.eval.value.record;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeUnit;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record BindingRecord(TOrderedMap<ConstKey, RecordScopeField> fields) implements Binding {
    @Override
    public EResult<CodeValue> bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
        var erb = new Erb(loc);
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : fields.entrySet()) {
            switch (entry.getValue()) {
                case RecordScopeField.Scope s -> {
                    var useOpt = erb.mustEr(s.binding()
                            .bindingUse(xx, loc, new BindingSetterRecordField(entry.getKey(), setter), Code.none(loc)));
                    if (useOpt.optIsSome()) parts.put(entry.getKey(), EResult.ok(useOpt.optUnwrap()));
                }
            }
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(xx.target.targetRecord(xx, loc, code, parts));
    }

    public EResult<CodeValue> fieldUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code, ConstKey key) {
        return switch (fields.getOpt(key).optUnwrap()) {
            case RecordScopeField.Scope s ->
                s.binding().bindingUse(xx, loc, new BindingSetterRecordField(key, setter), code);
        };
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
            var s = MustCast.mustCast(RecordScopeField.Scope.class, entry.getValue());
            var otherBindings = new TList<Binding>(others.size());
            for (var other : others) {
                otherBindings.add(MustCast.mustCast(
                                RecordScopeField.Scope.class,
                                MustCast.mustCast(BindingRecord.class, other)
                                        .fields
                                        .getOpt(key)
                                        .optUnwrap())
                        .binding());
            }
            switch (s.binding().bindingMerge(xx, loc, otherBindings)) {
                case EResult.Ok<Binding> result -> merged.put(key, new RecordScopeField.Scope(result.value()));
                case EResult.Mixed<Binding> result -> {
                    errors.addAll(result.errors());
                    merged.put(key, new RecordScopeField.Scope(result.value()));
                }
                case EResult.Errs<Binding> result -> {
                    errors.addAll(result.errors());
                    merged.put(key, s);
                }
            }
        }
        if (!errors.isEmpty()) return EResult.errs(errors);
        return EResult.ok(new BindingRecord(merged));
    }

    @Override
    public EResult<Opt<CodeValue>> bindingDrop(ExprContext xx, QExprId loc) {
        var erb = new Erb(loc);
        var keys = new TList<ConstKey>(fields.size());
        keys.addAll(fields.keySet());
        var parts = new TList<CodeValue>();
        boolean ended = false;
        for (int i = keys.size() - 1; i >= 0 && !ended; i--) {
            switch (fields.getOpt(keys.get(i)).optUnwrap()) {
                case RecordScopeField.Scope s -> {
                    var dropOpt = erb.mustEr(s.binding().bindingDrop(xx, loc));
                    if (dropOpt.optIsNone() || dropOpt.optUnwrap().optIsNone()) continue;
                    var part = dropOpt.optUnwrap().optUnwrap();
                    parts.add(part);
                    ended = part.controlEnded();
                }
            }
        }
        if (!erb.errors().isEmpty()) return erb.failed();
        if (parts.isEmpty()) return EResult.ok(Opt.none());
        return switch (Eval.dropSeq(xx, loc, parts)) {
            case EResult.Ok<CodeValue> result -> EResult.ok(Opt.some(result.value()));
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    private record BindingSetterRecordField(ConstKey key, BindingSetter parent) implements BindingSetter {
        private Opt<BindingRecord> record(ExprContext xx, QExprId loc) {
            return switch (parent.bindingSetterGet(xx, loc)) {
                case Opt.Some<Binding> opt -> Opt.some((BindingRecord) opt.value());
                case Opt.None<Binding> opt -> Opt.none();
            };
        }

        @Override
        public Opt<Binding> bindingSetterGet(ExprContext xx, QExprId loc) {
            return switch (record(xx, loc)) {
                case Opt.Some<BindingRecord> opt ->
                    switch (opt.value().fields().getOpt(key).optUnwrap()) {
                        case RecordScopeField.Scope scope -> Opt.some(scope.binding());
                    };
                case Opt.None<BindingRecord> opt -> Opt.none();
            };
        }

        @Override
        public EResult<CompositeUnit> bindingSetterSet(
                ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
            var recordOpt = record(xx, loc);
            if (recordOpt.optIsNone()) return EResult.err(loc, "set: the record is no longer in scope");
            var replaced = new TOrderedMap<ConstKey, RecordScopeField>();
            for (var entry : recordOpt.optUnwrap().fields().entrySet()) {
                replaced.put(
                        entry.getKey(),
                        entry.getKey().equals(key) ? new RecordScopeField.Scope(newBinding) : entry.getValue());
            }
            return parent.bindingSetterSet(xx, loc, new BindingRecord(replaced), dropModified);
        }
    }
}
