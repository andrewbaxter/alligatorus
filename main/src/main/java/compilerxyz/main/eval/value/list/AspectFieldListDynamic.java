package compilerxyz.main.eval.value.list;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.int_.TypeIntDynamic;
import compilerxyz.main.gen.AspectField;

public record AspectFieldListDynamic<T extends Type>(TypeListDynamic<T> type) implements AspectField {
    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        if (ck.equals(TypeListDynamic.LEN_KEY)) {
            return switch (DynUtil.valueReg(xx, loc, self)) {
                case EResult.Ok<CodeDynamicReg> result -> {
                    var b = new JavaBytecodeBuilder(loc);
                    var out = b.invokeVirtual(
                            type.storeName, "size", TypeListDynamic.SIZE_DESCRIPTOR, b.reg(result.value()));
                    yield EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeIntDynamic()));
                }
                case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
            };
        }
        var methodOpt = type.methodTypes(xx).getOpt(ck);
        if (methodOpt.optIsNone()) {
            return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on list");
        }
        return EResult.ok(DynUtil.methodRefOn(self, methodOpt.optUnwrap()));
    }
}
