package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectField;

public record AspectFieldMapEntryDynamic(TypeMapEntryDynamic type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        var specOpt = type.fieldSpecs().getOpt(ck);
        if (specOpt.optIsNone()) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on map entry");
        }
        var spec = specOpt.optUnwrap();
        return switch (DynUtil.valueReg(xx, loc, self)) {
            case EResult.Ok<CodeDynamicReg> result -> {
                var b = new JavaBytecodeBuilder(loc);
                var out = TypeMapEntryDynamic.fieldReg(xx, b, b.reg(result.value()), spec);
                yield EResult.ok(DynUtil.regToValue(xx, b.code(), out, spec.type()));
            }
            case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
        };
    }
}
