package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.BindingSlot;
import compilerxyz.main.eval.BindingSlotDynamic;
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
                        case CompositeField.Slot s -> new CompositeScopeField.Slot(s.type());
                        case CompositeField.Held h ->
                            new CompositeScopeField.Scope(new BindingValue(h.result()
                                    .requireValue("TypeCompositeDynamic::initialBind held")
                                    .value()
                                    .optUnwrap()));
                    });
        }
        return EResult.ok(new BindingCompositeDynamic(type.kind(), scope, BindingSlotDynamic.idOf(slot)));
    }
}
