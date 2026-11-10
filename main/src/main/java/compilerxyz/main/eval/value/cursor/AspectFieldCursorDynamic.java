package compilerxyz.main.eval.value.cursor;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectField;

public record AspectFieldCursorDynamic(TypeCursorDynamic type) implements AspectField {
    static final ConstKey STEP_KEY = new ConstKey.Str("step");
    static final ConstKey GET_KEY = new ConstKey.Str("get");

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        if (DynUtil.runtimeValue(self).optIsNone()) {
            return EResult.err(loc, "cursor: method receiver has no dynamic source");
        }
        if (key.equals(STEP_KEY)) return EResult.ok(DynUtil.methodRefOn(self, new TypeCursorStepDynamic(type)));
        if (key.equals(GET_KEY)) return EResult.ok(DynUtil.methodRefOn(self, new TypeCursorGetDynamic(type)));
        return EResult.err(loc, "Field " + key.constKeyToCanonical() + " not found on cursor (step, get)");
    }
}
