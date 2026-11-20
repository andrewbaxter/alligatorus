package compilerxyz.main.eval.value.array;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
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
        var elementDesc = JvmSort.descriptor(xx, elementType);
        if (n > 0 && JavaConstArray.encodable(elementDesc)) {
            var values = new TList<Object>(n);
            for (int i = 0; i < n; i++) values.add(Array.get(data, i));
            var made = b.arrayClone(b.constArray(elementDesc, JavaConstArray.encode(elementDesc, values)));
            return EResult.ok(DynUtil.regToValue(b.code(), made, dynamic));
        }
        var erb = new Erb(loc);
        var regs = new TList<JavaBytecodeReg>(n);
        for (int i = 0; i < n; i++) {
            var elementOpt = erb.mustEr(ConstHost.elementRegister(xx, loc, elementType, Array.get(data, i)));
            if (elementOpt.optIsSome()) regs.add(b.reg(elementOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var made = b.newArray(elementDesc, regs);
        return EResult.ok(DynUtil.regToValue(b.code(), made, dynamic));
    }
}
