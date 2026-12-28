package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ExprSubErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.CompositeUnit;
import compilerxyz.main.eval.value.ValueDynamicSource;
import compilerxyz.main.gen.AspectFieldUseDynamic;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.gen.BindingSetter;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record BindingCompositeDynamic(TOrderedMap<ConstKey, CompositeScopeField> fields, BindingId slot)
        implements Binding {
    @Override
    public EResult<CodeValue> bindingUse(ExprContext xx, QExprId loc, BindingSetter setter, Code code) {
        var base = new ValueDynamicSource.Slot(slot, setter);
        var held = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        var typeFields = new TOrderedMap<ConstKey, CompositeField>();
        var heldRuntime = false;
        var erb = new Erb(loc);
        for (var entry : fields.entrySet()) {
            switch (entry.getValue()) {
                case CompositeScopeField.Slot s -> typeFields.put(entry.getKey(), new CompositeField.Slot(s.type()));
                case CompositeScopeField.Scope s -> {
                    var useOpt = erb.mustEr(s.binding()
                            .bindingUse(
                                    xx, loc, new BindingSetterCompositeField(entry.getKey(), setter), Code.none(loc)));
                    if (useOpt.optIsNone()) continue;
                    var use = EResult.ok(useOpt.optUnwrap());
                    var useValue = useOpt.optUnwrap().value();
                    if (useValue.optIsSome() && TypeCompositeDynamic.register(xx, useValue.optUnwrap())) {
                        heldRuntime = true;
                    }
                    held.put(entry.getKey(), use);
                    typeFields.put(entry.getKey(), new CompositeField.Held(use));
                }
            }
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var type = new TypeCompositeDynamic(IOrderedMap.from(typeFields));
        if (!heldRuntime) {
            return EResult.ok(new CodeValue(
                    code, EvalOutcome.ofValue(new ValueCompositeDynamic(type, new CompositeSource.Whole(base)))));
        }
        var sort = type.slotSort(xx);
        var klass = type.klass(xx);
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : fields.entrySet()) {
            switch (entry.getValue()) {
                case CompositeScopeField.Slot s -> {
                    var childSource = new ValueDynamicSource.Field(
                            base,
                            klass,
                            CompositeClassEmitter.slotFieldName(
                                    sort.slotOfKey().getOpt(entry.getKey()).optUnwrap()),
                            CompositeClassEmitter.slotDescriptor(xx, s.type()));
                    var fieldUse = switch (GenAspectFieldUseDynamic.get(xx, loc, s.type())) {
                        case EResult.Ok<AspectFieldUseDynamic> result -> result.value();
                        case EResult.Failed<AspectFieldUseDynamic> result ->
                            throw new IllegalStateException(
                                    "BindingCompositeDynamic slot field use: " + result.failedErrors());
                    };
                    parts.put(entry.getKey(), fieldUse.aspectFieldUseDynamicFieldUseDynamic(xx, loc, childSource));
                }
                case CompositeScopeField.Scope s ->
                    parts.put(entry.getKey(), held.getOpt(entry.getKey()).optUnwrap());
            }
        }
        return EResult.ok(TypeCompositeDynamic.compose(xx, code, parts));
    }

    @Override
    public Binding bindingFork() {
        var forked = new TOrderedMap<ConstKey, CompositeScopeField>();
        for (var entry : fields.entrySet()) {
            forked.put(
                    entry.getKey(),
                    switch (entry.getValue()) {
                        case CompositeScopeField.Scope s ->
                            new CompositeScopeField.Scope(s.binding().bindingFork());
                        case CompositeScopeField.Slot s -> s;
                    });
        }
        return new BindingCompositeDynamic(forked, slot);
    }

    @Override
    public EResult<Binding> bindingMerge(ExprContext xx, QExprId loc, TList<Binding> others) {
        var errors = new TList<ExprErr>();
        var merged = new TOrderedMap<ConstKey, CompositeScopeField>();
        for (var entry : fields.entrySet()) {
            var key = entry.getKey();
            switch (entry.getValue()) {
                case CompositeScopeField.Scope s -> {
                    var otherBindings = new TList<Binding>(others.size());
                    var sameShape = true;
                    for (var other : others) {
                        switch (MustCast.mustCast(BindingCompositeDynamic.class, other)
                                .fields
                                .getOpt(key)
                                .optUnwrap()) {
                            case CompositeScopeField.Scope os -> otherBindings.add(os.binding());
                            case CompositeScopeField.Slot os -> sameShape = false;
                        }
                    }
                    if (!sameShape) {
                        errors.add(new ExprErr(
                                loc,
                                TList.of(new ExprSubErr.Opaque("cannot merge field " + key.constKeyToCanonical()
                                        + ": it has a different form across branches"))));
                        merged.put(key, s);
                        continue;
                    }
                    switch (s.binding().bindingMerge(xx, loc, otherBindings)) {
                        case EResult.Ok<Binding> result ->
                            merged.put(key, new CompositeScopeField.Scope(result.value()));
                        case EResult.Mixed<Binding> result -> {
                            errors.addAll(result.errors());
                            merged.put(key, new CompositeScopeField.Scope(result.value()));
                        }
                        case EResult.Errs<Binding> result -> {
                            errors.addAll(result.errors());
                            merged.put(key, s);
                        }
                    }
                }
                case CompositeScopeField.Slot s -> {
                    for (var other : others) {
                        var otherField = MustCast.mustCast(BindingCompositeDynamic.class, other)
                                .fields
                                .getOpt(key)
                                .optUnwrap();
                        var otherIsSlot = switch (otherField) {
                            case CompositeScopeField.Slot os -> true;
                            case CompositeScopeField.Scope os -> false;
                        };
                        if (!otherIsSlot) {
                            errors.add(new ExprErr(
                                    loc,
                                    TList.of(new ExprSubErr.Opaque("cannot merge field " + key.constKeyToCanonical()
                                            + ": it has a different form across branches"))));
                            break;
                        }
                    }
                    merged.put(key, s);
                }
            }
        }
        if (!errors.isEmpty()) return EResult.errs(errors);
        return EResult.ok(new BindingCompositeDynamic(merged, slot));
    }

    @Override
    public EResult<Opt<CodeValue>> bindingDrop(ExprContext xx, QExprId loc) {
        return Binding.bindingDrop(xx, loc, this);
    }

    private record BindingSetterCompositeField(ConstKey key, BindingSetter parent) implements BindingSetter {
        private Opt<BindingCompositeDynamic> composite(ExprContext xx, QExprId loc) {
            return switch (parent.bindingSetterGet(xx, loc)) {
                case Opt.Some<Binding> opt -> Opt.some(MustCast.mustCast(BindingCompositeDynamic.class, opt.value()));
                case Opt.None<Binding> opt -> Opt.none();
            };
        }

        @Override
        public Opt<Binding> bindingSetterGet(ExprContext xx, QExprId loc) {
            return switch (composite(xx, loc)) {
                case Opt.Some<BindingCompositeDynamic> opt ->
                    switch (opt.value().fields().getOpt(key).optUnwrap()) {
                        case CompositeScopeField.Scope compositeScopeField -> Opt.some(compositeScopeField.binding());
                        case CompositeScopeField.Slot compositeScopeField -> Opt.none();
                    };
                case Opt.None<BindingCompositeDynamic> opt -> Opt.none();
            };
        }

        @Override
        public EResult<CompositeUnit> bindingSetterSet(
                ExprContext xx, QExprId loc, Binding newBinding, boolean dropModified) {
            var compositeOpt = composite(xx, loc);
            if (compositeOpt.optIsNone()) return EResult.err(loc, "set: the composite is no longer in scope");
            var composite = compositeOpt.optUnwrap();
            var replaced = new TOrderedMap<ConstKey, CompositeScopeField>();
            for (var entry : composite.fields().entrySet()) {
                replaced.put(
                        entry.getKey(),
                        entry.getKey().equals(key) ? new CompositeScopeField.Scope(newBinding) : entry.getValue());
            }
            return parent.bindingSetterSet(
                    xx, loc, new BindingCompositeDynamic(replaced, composite.slot()), dropModified);
        }
    }
}
