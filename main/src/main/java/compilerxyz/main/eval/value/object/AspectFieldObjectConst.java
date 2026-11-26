package compilerxyz.main.eval.value.object;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.function.TypeMethodDynamic;
import compilerxyz.main.eval.value.source_interface.TypeInterfaceMethodBuiltin;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.MustCast;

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
        var todOpt = AspectLookup.getMaybe(
                xx, inner, GenTrivialIdentityAspects.TYPE_OBJECT_DYNAMIC_IDENTITY, TypeObjectDynamic.class);
        if (todOpt.optIsSome() && todOpt.optUnwrap().interfaceRepresented().optIsSome()) {
            var tod = todOpt.optUnwrap();
            for (var m : tod.methods()) {
                if (key.equals(new ConstKey.Str(m.langName()))) {
                    var mt = MustCast.mustCast(TypeMethodDynamic.class, m.funcType());
                    var refType = new TypeInterfaceMethodBuiltin(tod, m.langName(), mt);
                    return EResult.ok(
                            new CodeValue(self.code(), EvalOutcome.ofValue(new ValueObjectConst(refType, refType))));
                }
            }
            return EResult.err(loc, "Method " + key.constKeyToCanonical() + " not found on interface");
        }
        return EResult.err(
                loc, type.typeDesc() + "::field: no field " + key.constKeyToCanonical() + " on " + inner.typeDesc());
    }
}
