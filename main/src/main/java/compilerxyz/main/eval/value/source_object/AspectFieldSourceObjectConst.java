package compilerxyz.main.eval.value.source_object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;

public record AspectFieldSourceObjectConst(TypeSourceObjectConst type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        TypeSourceObjectDynamic dynType = type.dynamic();
        if (DynUtil.dynamicHasCode(self)) {
            return GenAspectField.getMaybe(xx, dynType).optUnwrap().aspectFieldField(xx, loc, self, key);
        }
        var selfCodeRes = new ConvertSourceObjectConst(type).convertToDynamic(xx, loc, self);
        return switch (selfCodeRes) {
            case EResult.Ok<CodeValue> result ->
                GenAspectField.getMaybe(xx, dynType).optUnwrap().aspectFieldField(xx, loc, result.value(), key);
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }
}
