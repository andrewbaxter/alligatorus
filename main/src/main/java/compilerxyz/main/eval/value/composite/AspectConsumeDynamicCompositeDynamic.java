package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConsumeDynamic;

public record AspectConsumeDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectConsumeDynamic {
    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        return type.instantiate(xx, loc, cv);
    }
}
