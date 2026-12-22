package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.AspectConsumeDynamic;

public record AspectConsumeDynamicSourceObjectDynamic(TypeSourceObjectDynamic type) implements AspectConsumeDynamic {

    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeSourceObjectDynamic::toDynamic: no compile-time value");
        }
        return EResult.ok(cv);
    }
}
