package compilerxyz.main.eval.value.string;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectConsumeDynamic;
import compilerxyz.prelude.util.MustCast;

public final class AspectConsumeDynamicStringDynamic implements AspectConsumeDynamic {
    public static final AspectConsumeDynamicStringDynamic INSTANCE = new AspectConsumeDynamicStringDynamic();

    private AspectConsumeDynamicStringDynamic() {}

    @Override
    public EResult<CodeValue> aspectConsumeDynamicToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsSome() && DynUtil.runtimeValue(cv).optIsNone()) {
            var v = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap());
            var b = new JavaBytecodeBuilder(loc);
            var carryRes = b.addCode(loc, cv.code());
            if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
            var str = MustCast.mustCast(String.class, v.data());
            return EResult.ok(DynUtil.regToValueConst(b.code(), cv.code(), b.constString(str), v.type(), str));
        }
        return EResult.ok(cv);
    }
}
