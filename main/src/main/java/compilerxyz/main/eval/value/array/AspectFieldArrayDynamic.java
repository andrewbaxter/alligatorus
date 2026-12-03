package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.array.TypeArrayDynamic.FieldSpec;
import compilerxyz.main.eval.value.int_.TypeIntDynamic;
import compilerxyz.main.gen.AspectField;

public record AspectFieldArrayDynamic<T extends Type>(TypeArrayDynamic<T> type) implements AspectField {

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        var specOpt = type.fieldSpecs().getOpt(ck);
        if (specOpt.optIsNone()) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on array");
        }
        return switch (specOpt.optUnwrap()) {
            case FieldSpec.Length() ->
                switch (DynUtil.valueReg(xx, loc, self)) {
                    case EResult.Ok<CodeDynamicReg> result -> {
                        var b = new JavaBytecodeBuilder(loc);
                        var out = type.length(b, b.reg(result.value()));
                        yield EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeIntDynamic()));
                    }
                    case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
                };
            case FieldSpec.Method m -> EResult.ok(DynUtil.methodRefOn(self, m.type()));
        };
    }
}
