package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectInstantiateDynamic;

public record AspectInstantiateDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectInstantiateDynamic {

    @Override
    public EResult<CodeValue> aspectInstantiateDynamicInstantiate(ExprContext xx, QExprId loc, CodeValue cv) {
        return type.instantiate(xx, loc, cv);
    }
}
