package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamic;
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
        var erb = new Erb(loc);
        var partsOpt = erb.mustEr(Eval.recordParts(xx, loc, argValue, 2, "map.put (key, value)"));
        if (partsOpt.optIsNone()) return erb.failed();
        var parts = partsOpt.optUnwrap();

        var keyConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, type.keyType(), parts.get(0)));
        Opt<CodeDynamicReg> keyDynOpt = keyConvertedOpt.optIsNone()
                ? Opt.none()
                : erb.mustEr(DynUtil.materialize(xx, loc, keyConvertedOpt.optUnwrap()));
        var valConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, type.valueType(), parts.get(1)));
        Opt<CodeDynamicReg> valDynOpt = valConvertedOpt.optIsNone()
                ? Opt.none()
                : erb.mustEr(DynUtil.materialize(xx, loc, valConvertedOpt.optUnwrap()));
        var selfOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (keyDynOpt.optIsNone() || valDynOpt.optIsNone() || selfOpt.optIsNone()) return erb.failed();
        var mapName = JavaInternalName.fromClass(TOrderedMap.class);
        var putDesc = JavaMethodDescriptor.fromParts(
                JavaDataDescriptor.DESC_VOID, TList.of(JvmConstants.DESC_OBJECT, JvmConstants.DESC_OBJECT));
        var b = new JavaBytecodeBuilder(loc);
        var selfReg = b.reg(selfOpt.optUnwrap());
        var argumentAdd = b.addCode(loc, argument.code());
        if (argumentAdd.optIsSome()) return EResult.errs(argumentAdd.optUnwrap());
        var k = b.reg(keyDynOpt.optUnwrap());
        var v = b.reg(valDynOpt.optUnwrap());
        b.invokeVirtualVoid(mapName, "put", putDesc, selfReg, k, v);
        return EResult.ok(new CodeValue(Code.target(CodeDynamic.MEMBER, b.code()), EvalOutcome.NO_VALUE));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
