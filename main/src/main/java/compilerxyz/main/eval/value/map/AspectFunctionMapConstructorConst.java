package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.EvalRootEmitter;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.TargetDynamic;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionMapConstructorConst(TypeMapConstructorConst type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        Opt.Some<Value> argSome;
        switch (argument.value()) {
            case Opt.Some<Value> s -> argSome = s;
            case Opt.None<Value> n -> {
                return EResult.err(loc, "TypeMapConstructorConst::call: argument must have a compile-time value");
            }
        }
        var argValue = argSome.value();
        var partsRes = Eval.recordParts(xx, loc, argValue, 2, "map (key_type, value_type)");
        if (partsRes.hasErrors()) return partsRes.reerr();
        var parts = partsRes.requireValue("map parts");
        var keyCv = parts.get(0);
        var valueCv = parts.get(1);
        Opt.Some<Value> keySome;
        switch (keyCv.value()) {
            case Opt.Some<Value> s -> keySome = s;
            case Opt.None<Value> n -> {
                return EResult.err(loc, "TypeMapConstructorConst::call: key slot has no compile-time value");
            }
        }
        Opt.Some<Value> valueSome;
        switch (valueCv.value()) {
            case Opt.Some<Value> s -> valueSome = s;
            case Opt.None<Value> n -> {
                return EResult.err(loc, "TypeMapConstructorConst::call: value slot has no compile-time value");
            }
        }
        var keyValue = keySome.value();
        var valueValue = valueSome.value();
        var keyAtOpt = GenAspectType.getMaybe(xx, keyValue.valueType());
        var valueAtOpt = GenAspectType.getMaybe(xx, valueValue.valueType());
        if (keyAtOpt.optIsNone() || valueAtOpt.optIsNone()) {
            var keyMat = DynUtil.materialize(xx, loc, GenType.dynamicType(), keyCv);
            if (keyMat.hasErrors()) return keyMat.reerr();
            var valueMat = DynUtil.materialize(xx, loc, GenType.dynamicType(), valueCv);
            if (valueMat.hasErrors()) return valueMat.reerr();
            var b = new JavaBytecodeBuilder(loc);
            var carryRes = b.addCode(loc, self.code());
            if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
            var keyReg = b.reg(keyMat.requireValue("map constructor key"));
            var valueReg = b.reg(valueMat.requireValue("map constructor value"));
            var xxReg = b.getStatic(
                    TargetDynamic.evalRootOf(xx),
                    EvalRootEmitter.EXPR_CONTEXT_FIELD,
                    EvalRootEmitter.DESC_EXPR_CONTEXT);
            var out = b.invokeStatic(GenCodegenDescriptors.DYN_RUNTIME_MAP_TYPE, xxReg, keyReg, valueReg);
            return EResult.ok(DynUtil.regToValue(b.code(), out, GenType.dynamicType()));
        }
        var keyType = keyAtOpt.optUnwrap().aspectTypeType(keyValue);
        var valueType = valueAtOpt.optUnwrap().aspectTypeType(valueValue);
        var keyBoxedRes = DynUtil.requireBoxedTypeArgument(xx, loc, "map key type", keyType);
        if (keyBoxedRes.hasErrors()) return keyBoxedRes.reerr();
        var valueBoxedRes = DynUtil.requireBoxedTypeArgument(xx, loc, "map value type", valueType);
        if (valueBoxedRes.hasErrors()) return valueBoxedRes.reerr();
        var mapType = new TypeMapDynamic<>(TypeForms.dynamicForm(xx, keyType), TypeForms.dynamicForm(xx, valueType));
        var concatRes = Eval.codeConcat(xx, loc, self.code(), argument.code());
        if (concatRes.hasErrors()) return concatRes.reerr();
        return EResult.ok(new CodeValue(
                concatRes.requireValue("concat"),
                EvalOutcome.ofValue(new ValueObjectConst(new TypeTypeMap<>(mapType), mapType))));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
