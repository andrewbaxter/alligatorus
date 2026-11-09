package compilerxyz.main.eval.value.composite;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectField;
import compilerxyz.prelude.util.Opt;

public record AspectFieldCompositeDynamic(TypeCompositeDynamic type) implements AspectField {
    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue value, ConstKey key) {
        return type.accessOrDrop(xx, loc, value, Opt.some(key));
    }
}
