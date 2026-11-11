package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectFunctionMapPutFnDynamic(TypeMapPutFnDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "TypeMapPutFnDynamic::call: argument has no compile-time value");
        }
        var argValue = argument.value().optUnwrap();
        var partsRes = Eval.recordParts(xx, loc, argValue, 2, "map.put (key, value)");
        if (partsRes.hasErrors()) return partsRes.reerr();
        var parts = partsRes.requireValue("map.put parts");

        var keyConvertedRes = Eval.typecheckConvert(xx, loc, type.keyType(), parts.get(0));
        EResult<CodeDynamicReg> keyDynRes = keyConvertedRes.hasErrors()
                ? keyConvertedRes.reerr()
                : DynUtil.materialize(xx, loc, keyConvertedRes.requireValue("put key converted"));
        var valConvertedRes = Eval.typecheckConvert(xx, loc, type.valueType(), parts.get(1));
        EResult<CodeDynamicReg> valDynRes = valConvertedRes.hasErrors()
                ? valConvertedRes.reerr()
                : DynUtil.materialize(xx, loc, valConvertedRes.requireValue("put value converted"));
        var selfRes = DynUtil.valueReg(xx, loc, self);
        if (keyDynRes.hasErrors() || valDynRes.hasErrors() || selfRes.hasErrors()) {
            return EResult.errsOf(keyDynRes, valDynRes, selfRes);
        }
        var mapName = JavaInternalName.fromClass(TOrderedMap.class);
        var putDesc = JavaMethodDescriptor.fromParts(
                JavaDataDescriptor.DESC_VOID, TList.of(JvmConstants.DESC_OBJECT, JvmConstants.DESC_OBJECT));
        var b = new JavaBytecodeBuilder(loc);
        var selfReg = b.reg(selfRes.requireValue("selfDyn"));
        var argumentAdd = b.addCode(loc, argument.code());
        if (argumentAdd.optIsSome()) return EResult.errs(argumentAdd.optUnwrap());
        var k = b.reg(keyDynRes.requireValue("toDynamic key"));
        var v = b.reg(valDynRes.requireValue("toDynamic value"));
        b.invokeVirtualVoid(mapName, "put", putDesc, selfReg, k, v);
        return EResult.ok(new CodeValue(Code.target(b.code()), EvalOutcome.NO_VALUE));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
