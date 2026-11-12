package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.gen.AspectLift;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectLiftCompositeDynamic(TypeCompositeDynamic type) implements AspectLift {
    @Override
    public EResult<Value> aspectLiftLift(ExprContext xx, QExprId loc, Object externalHostValue) {
        var sort = type.slotSort(xx);
        var expected = CompositeClassEmitter.getOrEmit(xx, sort.sortedTypes());
        if (!expected.isInstance(externalHostValue)) {
            return EResult.err(
                    loc,
                    "lift " + type.typeDesc() + ": expected " + expected.getName() + ", got "
                            + externalHostValue.getClass().getName());
        }
        var parts = new TOrderedMap<ConstKey, EResult<CodeValue>>();
        var errors = new TList<ExprErr>();
        for (var entry : type.fields()) {
            switch (entry.getValue()) {
                case CompositeField.Held held -> parts.put(entry.getKey(), held.result());
                case CompositeField.Slot slot -> {
                    var raw = CompositeClassEmitter.slotGet(
                            expected, sort.slotOfKey().getOpt(entry.getKey()).optUnwrap(), externalHostValue);
                    switch (GenAspectLift.getMaybe(xx, slot.type()).optUnwrap().aspectLiftLift(xx, loc, raw)) {
                        case EResult.Ok<Value> liftedOk ->
                            parts.put(
                                    entry.getKey(),
                                    EResult.ok(new CodeValue(Code.none(loc), EvalOutcome.ofValue(liftedOk.value()))));
                        case EResult.Failed<Value> f -> errors.addAll(f.failedErrors());
                    }
                }
            }
        }
        if (!errors.isEmpty()) return EResult.errs(errors);
        return EResult.ok(TypeCompositeDynamic.hostValue(parts));
    }
}
