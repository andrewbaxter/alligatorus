package compilerxyz.main.eval.value.ubyte;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.gen.AspectField;
import compilerxyz.main.gen.GenAspectField;

public final class AspectFieldUbyteDynamicBox implements AspectField {
    public static final AspectFieldUbyteDynamicBox INSTANCE = new AspectFieldUbyteDynamicBox();

    private AspectFieldUbyteDynamicBox() {}

    @Override
    public EResult<CodeValue> aspectFieldField(ExprContext xx, QExprId loc, CodeValue self, ConstKey key) {
        var unboxed = new TypeUbyteDynamic();
        CodeDynamicReg selfDyn;
        switch (DynUtil.valueReg(xx, loc, self)) {
            case EResult.Ok<CodeDynamicReg> result -> selfDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var raw = Numerics.unbox(b, NumericKind.UBYTE, b.reg(selfDyn));
        var unboxedSelf = DynUtil.regToValue(xx, b.code(), raw, unboxed);
        return GenAspectField.getMaybe(xx, unboxed).optUnwrap().aspectFieldField(xx, loc, unboxedSelf, key);
    }
}
