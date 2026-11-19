package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaBytecodeReg;
import compilerxyz.main.eval.dynamic.JavaConstArray;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import java.lang.reflect.Array;

public record ConvertArrayConst<T extends Type>(TypeArrayConst<T> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var dynamic = new TypeArrayDynamic<>(TypeForms.dynamicForm(xx, type.elementType));
        var elementType = TypeForms.registerForm(xx, dynamic.elementType);
        var data = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        if (ConstHost.packedDescriptor(xx, type.elementType).optIsSome()) {
            return ConstHost.loadExternal(xx, loc, cv, dynamic, new ExternalHost.Data(data));
        }
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var n = Array.getLength(data);
        var elements = new TList<CodeDynamicReg>(n);
        var erb = new Erb(loc);
        for (int i = 0; i < n; i++) {
            var elementOpt = erb.mustEr(ConstHost.elementRegister(xx, loc, elementType, Array.get(data, i)));
            if (elementOpt.optIsSome()) elements.add(elementOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var elementDesc = JvmSort.descriptor(xx, elementType);
        var constant = JavaConstArray.fromElements(elementDesc, elements);
        if (constant.optIsSome()) {
            var made = b.arrayClone(b.constArray(elementDesc, constant.optUnwrap()));
            return EResult.ok(DynUtil.regToValue(b.code(), made, dynamic));
        }
        var regs = new TList<JavaBytecodeReg>(n);
        for (var element : elements) regs.add(b.reg(element));
        var made = b.newArray(elementDesc, regs);
        return EResult.ok(DynUtil.regToValue(b.code(), made, dynamic));
    }
}
