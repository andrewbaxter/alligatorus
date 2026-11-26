package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.prelude.util.MustCast;

public record ConvertEResultConst<T extends Type>(TypeEResultConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var dynamic = new TypeEResultDynamic<>(TypeForms.dynamicForm(xx, type.elementType));
        EResult<?> data = MustCast.mustCast(
                EResult.class,
                MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                        .data());
        Object payload;
        switch (data) {
            case EResult.Ok<?> result -> payload = result.value();
            case EResult.Failed<?> result -> {
                return ConstHost.loadExternal(xx, loc, cv, dynamic, new ExternalHost.Data(data));
            }
        }
        var elementType = TypeForms.registerForm(xx, dynamic.elementType());
        CodeDynamicReg payloadDyn;
        switch (ConstHost.elementRegister(xx, loc, elementType, payload)) {
            case EResult.Ok<CodeDynamicReg> result -> payloadDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var out = b.invokeStatic(GenCodegenDescriptors.E_RESULT_OK, b.reg(payloadDyn));
        return EResult.ok(DynUtil.regToValue(b.code(), out, dynamic));
    }
}
