package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectLiftCompositeDynamic(TypeCompositeDynamic type) implements AspectLift {
    @Override
    public EResult<Value> aspectLiftLift(ExprContext xx, QExprId loc, Object externalHostValue) {
        var slotsRes = liftSlots(xx, loc, type, externalHostValue);
        TOrderedMap<ConstKey, Value> slots;
        switch (slotsRes) {
            case EResult.Ok<TOrderedMap<ConstKey, Value>> result -> slots = result.value();
            case EResult.Failed<TOrderedMap<ConstKey, Value>> result -> {
                return result.failedReerr();
            }
        }
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        for (var entry : type.fields()) {
            switch (entry.getValue()) {
                case CompositeField.Held compositeField -> parts.put(entry.getKey(), compositeField.result());
                case CompositeField.Slot compositeField ->
                    parts.put(
                            entry.getKey(),
                            EResult.ok(new CodeValue(
                                    Code.none(loc),
                                    EvalOutcome.ofValue(
                                            slots.getOpt(entry.getKey()).optUnwrap()))));
            }
        }
        return EResult.ok(TypeCompositeDynamic.hostValue(parts));
    }

    public static EResult<TOrderedMap<ConstKey, Value>> liftSlots(
            ExprContext xx, QExprId loc, TypeCompositeDynamic type, Object externalHostValue) {
        var sort = type.slotSort(xx);
        var expected = CompositeClassEmitter.getOrEmit(xx, sort.sortedTypes());
        if (!expected.isInstance(externalHostValue)) {
            return EResult.err(
                    loc,
                    "lift " + type.typeDesc() + ": expected " + expected.getName() + ", got "
                            + externalHostValue.getClass().getName());
        }
        var out = new TOrderedMap<ConstKey, Value>();
        var erb = new Erb(loc);
        for (var entry : type.fields()) {
            switch (entry.getValue()) {
                case CompositeField.Held compositeField -> {}
                case CompositeField.Slot compositeField -> {
                    var raw = CompositeClassEmitter.slotGet(
                            expected, sort.slotOfKey().getOpt(entry.getKey()).optUnwrap(), externalHostValue);
                    switch (GenAspectLift.getMaybe(xx, compositeField.type())
                            .optUnwrap()
                            .aspectLiftLift(xx, loc, raw)) {
                        case EResult.Ok<Value> result -> out.put(entry.getKey(), result.value());
                        case EResult.Failed<Value> result -> {
                            erb.errPush("lift " + type.typeDesc() + ": field '"
                                    + entry.getKey().constKeyToCanonical() + "' of type "
                                    + compositeField.type().typeDesc() + " did not lift");
                            erb.errors().addAll(result.failedErrors());
                        }
                    }
                }
            }
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        return EResult.ok(out);
    }
}
