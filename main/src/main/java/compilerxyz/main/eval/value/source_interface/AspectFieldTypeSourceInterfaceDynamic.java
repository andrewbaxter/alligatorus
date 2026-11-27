package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectField;

public record AspectFieldTypeSourceInterfaceDynamic(TypeSourceInterfaceDynamic iface) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        InterfaceData frozen;
        switch (iface.cell().frozenAt(loc)) {
            case EResult.Ok<InterfaceData> result -> frozen = result.value();
            case EResult.Failed<InterfaceData> result -> {
                return result.failedReerr();
            }
        }
        InterfaceMethodData match = null;
        for (var m : frozen.methods) {
            if (key.equals(m.key)) {
                match = m;
                break;
            }
        }
        if (match == null) {
            return EResult.err(loc, "Method " + key.constKeyToCanonical() + " not found on interface");
        }
        var refType = new TypeInterfaceMethodDynamic(iface.cell(), match);
        Code carry = self.code();
        return EResult.ok(new CodeValue(carry, EvalOutcome.ofValue(new ValueObjectConst(refType, refType))));
    }
}
