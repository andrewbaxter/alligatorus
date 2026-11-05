package compilerxyz.main.eval.value.numeric;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConsumeDynamic;

public final class AspectConsumeDynamicJvmShortBoxed implements AspectConsumeDynamic {
    public static final AspectConsumeDynamicJvmShortBoxed INSTANCE = new AspectConsumeDynamicJvmShortBoxed();

    private AspectConsumeDynamicJvmShortBoxed() {}

    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.ok(cv);
    }
}
