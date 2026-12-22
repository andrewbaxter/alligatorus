package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.BindingSlot;
import compilerxyz.main.eval.BindingSlotDynamic;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.binding.BindingValue;
import compilerxyz.main.gen.AspectInitialBind;
import compilerxyz.main.gen.Binding;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectInitialBindCompositeDynamic(TypeCompositeDynamic type) implements AspectInitialBind {
    @Override
    public EResult<Binding> aspectInitialBindInitialBind(ExprContext xx, QExprId loc, BindingSlot slot) {
        var scope = new TOrderedMap<ConstKey, CompositeScopeField>();
        for (var entry : type.fields()) {
            scope.put(
                    entry.getKey(),
                    switch (entry.getValue()) {
                        case CompositeField.Slot compositeField -> new CompositeScopeField.Slot(compositeField.type());
                        case CompositeField.Held compositeField ->
                            switch (compositeField.result()) {
                                case EResult.Ok<CodeValue> result ->
                                    new CompositeScopeField.Scope(new BindingValue(
                                            result.value().value().optUnwrap()));
                                case EResult.Failed<CodeValue> result ->
                                    throw new IllegalStateException(
                                            "TypeCompositeDynamic::initialBind held: " + result.failedErrors());
                            };
                    });
        }
        return EResult.ok(new BindingCompositeDynamic(scope, BindingSlotDynamic.idOf(slot)));
    }
}
