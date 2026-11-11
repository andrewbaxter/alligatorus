package compilerxyz.main.eval.value.eresult;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.list.TypeListDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.prelude.util.TList;

final class EResultVariants {
    private EResultVariants() {}

    static EResult<CodeValue> value(
            ExprContext xx,
            QExprId loc,
            JavaBytecodeBuilder b,
            JavaBytecodeReg eresult,
            Type elementType,
            String what) {
        var value = b.invokeVirtual(GenCodegenDescriptors.E_RESULT_REQUIRE_VALUE, eresult, b.constString(what));
        var registerType = TypeForms.registerForm(xx, elementType);
        var elemDynRes = GenAspectDynamic.get(xx, loc, registerType);
        if (elemDynRes.hasErrors()) return elemDynRes.reerr();
        var elemDesc = elemDynRes.requireValue("EResultVariants value dynamic").aspectDynamicJvmClass(xx);
        if (elemDesc.value().startsWith("L") && !elemDesc.value().equals("Ljava/lang/Object;")) {
            value = b.checkcast(elemDesc, value);
        }
        return EResult.ok(DynUtil.regToValue(b.code(), value, registerType));
    }

    static CodeValue errs(JavaBytecodeBuilder b, JavaBytecodeReg eresult) {
        var errsOpt = b.invokeVirtual(GenCodegenDescriptors.E_RESULT_ERRORS_OPT, eresult);
        var errs = b.invokeVirtual(GenCodegenDescriptors.OPT_OPT_UNWRAP, errsOpt);
        var casted = b.checkcast(JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(TList.class)), errs);
        return DynUtil.regToValue(b.code(), casted, TypeListDynamic.ofObject(GenExprErr.dynamicType()));
    }
}
