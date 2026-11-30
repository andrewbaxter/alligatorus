package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectFieldTypeValue;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenType;

public record AspectFieldObjectConst(TypeObjectConst type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        if (self.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::field: self has no compile-time value");
        }
        var aspectTypeOpt = GenAspectType.getMaybe(xx, type);
        if (aspectTypeOpt.optIsNone()) {
            return EResult.err(
                    loc,
                    type.typeDesc() + "::field: a compile-time " + type.typeDesc()
                            + " has no fields; read them where it is a run-time value, before lowering it");
        }
        var inner = aspectTypeOpt.optUnwrap().aspectTypeType(self.value().optUnwrap());
        var holder = GenType.Holder.INSTANCE;
        var holderHasField = false;
        for (var f : holder.dataFields()) {
            if (key.equals(new ConstKey.Str(f.langName()))) holderHasField = true;
        }
        if (holder.interfaceRepresented.optIsNone()) {
            for (var m : holder.methods()) {
                if (key.equals(new ConstKey.Str(m.langName()))) holderHasField = true;
            }
        }
        if (holderHasField) {
            CodeValue selfLifted = self;
            if (!DynUtil.dynamicHasCode(self)) {
                switch (new ConvertObjectConst(type).convertToDynamic(xx, loc, self)) {
                    case EResult.Ok<CodeValue> result -> selfLifted = result.value();
                    case EResult.Failed<CodeValue> result -> {
                        return result.failedReerr();
                    }
                }
            }
            return new AspectFieldObjectDynamic(GenType.Holder.INSTANCE).aspectFieldField(xx, loc, selfLifted, key);
        }
        var typeValueField = GenAspectFieldTypeValue.getMaybe(xx, inner);
        if (typeValueField.optIsSome()) {
            return typeValueField.optUnwrap().aspectFieldTypeValueField(xx, loc, self, key);
        }
        return EResult.err(
                loc, type.typeDesc() + "::field: no field " + key.constKeyToCanonical() + " on " + inner.typeDesc());
    }
}
