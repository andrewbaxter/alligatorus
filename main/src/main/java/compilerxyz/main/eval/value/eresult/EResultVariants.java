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
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenExprErr;
import compilerxyz.prelude.util.TList;

final class EResultVariants {
    private EResultVariants() {}

    static EResult<CodeValue> okValue(
            ExprContext xx, QExprId loc, JavaBytecodeBuilder b, JavaBytecodeReg eresult, Type elementType) {
        var ok = b.checkcast(desc(EResult.Ok.class), eresult);
        return element(xx, loc, b, b.invokeVirtual(GenCodegenDescriptors.OK_VALUE, ok), elementType);
    }

    static EResult<CodeValue> mixedValue(
            ExprContext xx, QExprId loc, JavaBytecodeBuilder b, JavaBytecodeReg eresult, Type elementType) {
        var mixed = b.checkcast(desc(EResult.Mixed.class), eresult);
        return element(xx, loc, b, b.invokeVirtual(GenCodegenDescriptors.MIXED_VALUE, mixed), elementType);
    }

    static CodeValue errsErrors(JavaBytecodeBuilder b, JavaBytecodeReg eresult) {
        var errs = b.checkcast(desc(EResult.Errs.class), eresult);
        return errorList(b, b.invokeVirtual(GenCodegenDescriptors.ERRS_ERRORS, errs));
    }

    static CodeValue mixedErrors(JavaBytecodeBuilder b, JavaBytecodeReg eresult) {
        var mixed = b.checkcast(desc(EResult.Mixed.class), eresult);
        return errorList(b, b.invokeVirtual(GenCodegenDescriptors.MIXED_ERRORS, mixed));
    }

    private static JavaDataDescriptor desc(Class<?> klass) {
        return JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(klass));
    }

    private static EResult<CodeValue> element(
            ExprContext xx, QExprId loc, JavaBytecodeBuilder b, JavaBytecodeReg raw, Type elementType) {
        var value = raw;
        var registerType = TypeForms.registerForm(xx, elementType);
        AspectDynamic elemDyn;
        switch (GenAspectDynamic.get(xx, loc, registerType)) {
            case EResult.Ok<AspectDynamic> ok -> elemDyn = ok.value();
            case EResult.Failed<AspectDynamic> failed -> {
                return failed.failedReerr();
            }
        }
        var elemDesc = elemDyn.aspectDynamicJvmClass(xx);
        if (elemDesc.value().startsWith("L") && !elemDesc.value().equals("Ljava/lang/Object;")) {
            value = b.checkcast(elemDesc, value);
        }
        return EResult.ok(DynUtil.regToValue(b.code(), value, registerType));
    }

    private static CodeValue errorList(JavaBytecodeBuilder b, JavaBytecodeReg errors) {
        var casted = b.checkcast(desc(TList.class), errors);
        return DynUtil.regToValue(b.code(), casted, TypeListDynamic.ofObject(GenExprErr.dynamicType()));
    }
}
