package compilerxyz.main.eval.value.jvm_object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConsumeDynamic;

public final class AspectConsumeDynamicJvmObjectDynamic implements AspectConsumeDynamic {
    public static final AspectConsumeDynamicJvmObjectDynamic INSTANCE = new AspectConsumeDynamicJvmObjectDynamic();

    private AspectConsumeDynamicJvmObjectDynamic() {}

    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return EResult.ok(cv);
    }
}
