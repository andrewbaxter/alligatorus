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
        if (selfCodeRes.hasErrors()) return selfCodeRes.reerr();
        var selfDynamic = selfCodeRes.requireValue("TypeSourceObjectConst::field toDynamic");
        return GenAspectField.getMaybe(xx, dynType).optUnwrap().aspectFieldField(xx, loc, selfDynamic, key);
    }
}
