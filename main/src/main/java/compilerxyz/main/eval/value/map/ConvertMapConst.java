package compilerxyz.main.eval.value.map;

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
import compilerxyz.main.eval.value.ConstHost;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record ConvertMapConst<K extends Type, V extends Type>(TypeMapConst<K, V> type) {
    public EResult<CodeValue> convertToDynamic(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + "::toDynamic: CodeValue has no compile-time value");
        }
        var dynamic = type.dynamicPair(xx);
        var keyType = TypeForms.registerForm(xx, dynamic.keyType);
        var valueType = TypeForms.registerForm(xx, dynamic.valueType);
        var host = MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                .data();
        var mapIntname = JavaInternalName.fromClass(TOrderedMap.class);
        if (ConstHost.packedDescriptor(xx, type.keyType).optIsSome()
                && ConstHost.packedDescriptor(xx, type.valueType).optIsSome()) {
            return ConstHost.loadDataCopy(xx, loc, cv, dynamic, host, (cb, loaded) -> {
                var copy = cb.newInstance(mapIntname, JavaMethodDescriptor.fromConstructorParts(TList.of()));
                cb.invokeVirtualVoid(
                        mapIntname,
                        "putAll",
                        JavaMethodDescriptor.fromParts(
                                JavaDataDescriptor.DESC_VOID,
                                TList.of(JavaDataDescriptor.fromClass(TOrderedMap.class))),
                        copy,
                        loaded);
                return copy;
            });
        }
        var data = (TOrderedMap<?, ?>) MustCast.mustCast(TOrderedMap.class, host);
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var descObject = JavaDataDescriptor.fromClass(Object.class);
        var putDesc = JavaMethodDescriptor.fromParts(JavaDataDescriptor.DESC_VOID, TList.of(descObject, descObject));
        var keyRegs = new TList<JavaBytecodeReg>(data.size());
        var valueRegs = new TList<JavaBytecodeReg>(data.size());
        var erb = new Erb(loc);
        for (var entry : data.entrySet()) {
            var keyOpt = erb.mustEr(ConstHost.elementRegister(xx, loc, keyType, entry.getKey()));
            var valueOpt = erb.mustEr(ConstHost.elementRegister(xx, loc, valueType, entry.getValue()));
            if (keyOpt.optIsNone() || valueOpt.optIsNone()) continue;
            keyRegs.add(b.reg(keyOpt.optUnwrap()));
            valueRegs.add(b.reg(valueOpt.optUnwrap()));
        }
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var map = b.newInstance(mapIntname, JavaMethodDescriptor.fromConstructorParts(TList.of()));
        for (int i = 0; i < keyRegs.size(); i++) {
            b.invokeVirtualVoid(mapIntname, "put", putDesc, map, keyRegs.get(i), valueRegs.get(i));
        }
        return EResult.ok(DynUtil.regToValue(b.code(), map, dynamic));
    }
}
