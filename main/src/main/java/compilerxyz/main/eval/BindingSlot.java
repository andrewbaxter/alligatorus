package compilerxyz.main.eval;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;

@BuiltinFull(uniqueId = 6473L, scopeId = 3009)
@BuiltinPath("eval.binding_slot")
public interface BindingSlot {
    BindingSlot bindingSlotRetype(ExprContext xx, Type type);
}
