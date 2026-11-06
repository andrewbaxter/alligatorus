package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record ConvertEResultConst<T extends Type>(TypeEResultConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var dynamic = new TypeEResultDynamic<>(TypeForms.dynamicForm(xx, type.elementType));
        var data = MustCast.mustCast(
                EResult.class,
                MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                        .data());
        if (data.hasErrors()) {
            return ConstHost.loadExternal(xx, loc, cv, dynamic, new ExternalHost.Data(data));
        }
        var elementType = TypeForms.registerForm(xx, dynamic.elementType());
        var payloadRes = ConstHost.elementRegister(
                xx, loc, elementType, data.requireValue("TypeEResultConst::toDynamic payload"));
        if (payloadRes.hasErrors()) return payloadRes.reerr();
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var eresultIntname = JavaInternalName.fromClass(EResult.class);
        var out = b.invokeStatic(
                eresultIntname,
                "ok",
                JavaMethodDescriptor.fromParts(
                        JavaDataDescriptor.fromInternalName(eresultIntname), TList.of(JvmConstants.DESC_OBJECT)),
                b.reg(payloadRes.requireValue("TypeEResultConst::toDynamic payload register")));
        return EResult.ok(DynUtil.regToValue(b.code(), out, dynamic));
    }
}
