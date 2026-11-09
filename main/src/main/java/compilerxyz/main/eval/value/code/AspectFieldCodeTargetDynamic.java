package compilerxyz.main.eval.value.code;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.ValueDynamic;
import compilerxyz.main.gen.AspectField;

public final class AspectFieldCodeTargetDynamic implements AspectField {
    public static final AspectFieldCodeTargetDynamic INSTANCE = new AspectFieldCodeTargetDynamic();

    private AspectFieldCodeTargetDynamic() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        if (!ck.equals(TypeCodeTargetDynamic.CAST_KEY)) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on code.target");
        }
        var selfVdOpt = DynUtil.runtimeValue(self);
        if (selfVdOpt.optIsNone()) {
            return EResult.err(loc, "code.target: receiver has no dynamic source");
        }
        var selfVd = selfVdOpt.optUnwrap();
        return EResult.ok(new CodeValue(
                self.code(),
                EvalOutcome.ofValue(new ValueDynamic(selfVd.source(), new TypeCodeTargetCastFnDynamic()))));
    }
}
