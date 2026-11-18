package compilerxyz.main.gen;

import compilerxyz.main.eval.BindingSlot;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.Type;
import compilerxyz.prelude.annotations.BuiltinFull;

@BuiltinFull(uniqueId = 6353L)
public final class TryCatchClause {
    public final BindingSlot slot;
    public final Type excType;
    public final CodeValue body;

    public TryCatchClause(BindingSlot slot, Type excType, CodeValue body) {
        this.slot = slot;
        this.excType = excType;
        this.body = body;
    }
}
