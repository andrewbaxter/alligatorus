package compilerxyz.main.eval.value.list;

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
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenLists;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;

public record ConvertListConst<T extends Type>(TypeListConst<T> type) {
    public EResult<CodeValue> convertToDynamicShared(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var host = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        return ConstHost.loadExternal(
                xx,
                loc,
                cv,
                GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, type.elementType)),
                new ExternalHost.Data(host));
    }

    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var dynamic = GenLists.listDynamic(xx, TypeForms.dynamicForm(xx, type.elementType));
        var host = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        if (ConstHost.packedDescriptor(xx, type.elementType).optIsSome()) {
            return ConstHost.loadDataCopy(xx, loc, cv, dynamic, host, dynamic::emitStoreCopy);
        }
        var hostElements = TypeListConst.hostElements(host);
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        if (!hostElements.isEmpty() && dynamic.elementsEncodable(xx)) {
            return EResult.ok(DynUtil.regToValue(b.code(), dynamic.emitNewConst(xx, b, hostElements), dynamic));
        }
        var elementType = TypeForms.registerForm(xx, dynamic.elementType);
        var elements = new TList<CodeDynamicReg>();
        var erb = new Erb(loc);
        for (var data : hostElements) {
            var elementOpt = erb.mustEr(ConstHost.elementRegister(xx, loc, elementType, data));
            if (elementOpt.optIsSome()) elements.add(elementOpt.optUnwrap());
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var made = dynamic.emitNew(xx, loc, elements);
        return EResult.ok(DynUtil.regToValue(b.code(), b.reg(made), dynamic));
    }
}
