package compilerxyz.main.eval.value.float_;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConsumeDynamic;

public final class AspectConsumeDynamicFloatDynamicBox implements AspectConsumeDynamic {
    public static final AspectConsumeDynamicFloatDynamicBox INSTANCE = new AspectConsumeDynamicFloatDynamicBox();

    private AspectConsumeDynamicFloatDynamicBox() {}

    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.ok(cv);
    }
}
