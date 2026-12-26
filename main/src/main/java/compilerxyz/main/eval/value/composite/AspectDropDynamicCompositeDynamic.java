package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectDropDynamic;
import compilerxyz.prelude.util.Opt;

public record AspectDropDynamicCompositeDynamic(TypeCompositeDynamic type) implements AspectDropDynamic {
    @Override
    public EResult<CodeValue> aspectDropDynamicDrop(ExprContext xx, QExprId loc, CodeValue cv) {
        return type.accessOrDrop(xx, loc, cv, Opt.none());
    }
}
