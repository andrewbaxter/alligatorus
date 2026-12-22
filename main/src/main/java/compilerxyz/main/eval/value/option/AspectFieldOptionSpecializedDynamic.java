package compilerxyz.main.eval.value.option;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.value.bool.TypeBoolDynamic;
import compilerxyz.main.gen.AspectField;
import compilerxyz.prelude.util.TList;

public record AspectFieldOptionSpecializedDynamic<T extends Type>(TypeOptionSpecializedDynamic<T> type)
        implements AspectField {
    private static final ConstKey VALUE = new ConstKey.Str("value");
    private static final ConstKey IS_SOME = new ConstKey.Str("is_some");

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var ck = key;
        if (ck.equals(VALUE) || ck.equals(IS_SOME)) {
            CodeDynamicReg selfDyn;
            switch (DynUtil.valueReg(xx, loc, self)) {
                case EResult.Ok<CodeDynamicReg> result -> selfDyn = result.value();
                case EResult.Failed<CodeDynamicReg> result -> {
                    return result.failedReerr();
                }
            }
            var b = new JavaBytecodeBuilder(loc);
            var selfReg = b.reg(selfDyn);
            Type resultType;
            JavaBytecodeReg out;
            if (ck.equals(VALUE)) {
                out = b.invokeVirtual(
                        type.storeName,
                        "value",
                        JavaMethodDescriptor.fromParts(type.elementDescriptor(xx), TList.of()),
                        selfReg);
                resultType = type.elementType;
            } else {
                out = b.invokeVirtual(
                        type.storeName,
                        "isSome",
                        JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_BOOL, TList.of()),
                        selfReg);
                resultType = new TypeBoolDynamic();
            }
            return EResult.ok(DynUtil.regToValue(xx, b.code(), out, resultType));
        }
        return EResult.err(loc, "Field " + ck.constKeyToCanonical() + " not found on option");
    }
}
