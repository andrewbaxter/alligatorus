package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenAspectDynamicBoxed;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import java.lang.reflect.Array;
import java.util.Arrays;

public record ConvertArrayConst<T extends Type>(TypeArrayConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var dynamic = new TypeArrayDynamic<>(TypeForms.dynamicForm(xx, type.elementType));
        var elementType = TypeForms.registerForm(xx, dynamic.elementType);
        var data = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        if (GenAspectDynamicBoxed.getMaybe(xx, dynamic.elementType).optIsSome()) {
            var arrayDesc = dynamic.descriptor(xx);
            return ConstHost.loadDataCopy(
                    xx,
                    loc,
                    cv,
                    dynamic,
                    data,
                    (cb, array) -> cb.invokeStatic(
                            JavaInternalName.fromClass(Arrays.class),
                            "copyOf",
                            JavaMethodDescriptor.fromParts(arrayDesc, TList.of(arrayDesc, JavaDataDescriptor.DESC_INT)),
                            array,
                            dynamic.length(cb, array)));
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var n = Array.getLength(data);
        var regs = new TList<JavaBytecodeReg>(n);
        var erb = new Erb(loc);
        for (int i = 0; i < n; i++) {
            var elementOpt = erb.mustEr(ConstHost.elementRegister(xx, loc, elementType, Array.get(data, i)));
            if (elementOpt.optIsSome()) regs.add(b.reg(elementOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var made = b.newArray(JvmSort.descriptor(xx, elementType), regs);
        return EResult.ok(DynUtil.regToValue(b.code(), made, dynamic));
    }
}
