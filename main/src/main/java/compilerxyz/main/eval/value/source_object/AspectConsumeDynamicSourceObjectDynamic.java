package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectConsumeDynamic;

public record AspectConsumeDynamicSourceObjectDynamic(TypeSourceObjectDynamic type) implements AspectConsumeDynamic {

    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeSourceObjectDynamic::toDynamic: no compile-time value");
        }
        if (DynUtil.sourceOf(cv.value().optUnwrap()).optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: a constant has no runtime form");
        }
        return EResult.ok(cv);
    }
}
