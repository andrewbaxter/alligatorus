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
import compilerxyz.main.gen.AspectDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.prelude.util.TList;

final class EResultVariants {
    private EResultVariants() {}

    static JavaDataDescriptor desc(Class<?> klass) {
        return JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(klass));
    }

    static EResult<CodeValue> element(
            ExprContext xx, QExprId loc, JavaBytecodeBuilder b, JavaBytecodeReg raw, Type elementType) {
        var value = raw;
        var registerType = TypeForms.registerForm(xx, elementType);
        AspectDynamic elemDyn;
        switch (GenAspectDynamic.get(xx, loc, registerType)) {
            case EResult.Ok<AspectDynamic> result -> elemDyn = result.value();
            case EResult.Failed<AspectDynamic> result -> {
                return result.failedReerr();
            }
        }
        var elemDesc = elemDyn.aspectDynamicJvmClass(xx);
        if (elemDesc.value().startsWith("L") && !elemDesc.value().equals("Ljava/lang/Object;")) {
            value = b.checkcast(elemDesc, value);
        }
        return EResult.ok(DynUtil.regToValue(xx, b.code(), value, registerType));
    }

    static CodeValue errorList(ExprContext xx, JavaBytecodeBuilder b, JavaBytecodeReg errors) {
        var casted = b.checkcast(desc(TList.class), errors);
        return DynUtil.regToValue(xx, b.code(), casted, TypeListDynamic.ofObject(GenExprErr.dynamicType()));
    }
}
