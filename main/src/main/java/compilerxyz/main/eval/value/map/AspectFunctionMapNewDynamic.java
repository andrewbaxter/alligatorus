package compilerxyz.main.eval.value.map;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public record AspectFunctionMapNewDynamic(TypeMapNewDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        var erb = new Erb(loc);
        erb.mustDrain(DynUtil.requireBoxedTypeArgument(xx, loc, "map key type", type.keyType()));
        erb.mustDrain(DynUtil.requireBoxedTypeArgument(xx, loc, "map value type", type.valueType()));
        if (!erb.errors().isEmpty()) return erb.failed();
        var instanceType = new TypeMapDynamic(type.keyType(), type.valueType());
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "TypeMapNewDynamic::call: argument has no compile-time value");
        }
        var argType = argument.value().optUnwrap().valueType();
        if (Eval.recordIsEmpty(xx, argType)) {
            var b = new JavaBytecodeBuilder(loc);
            var selfRes = b.addCode(loc, self.code());
            if (selfRes.optIsSome()) return EResult.errs(selfRes.optUnwrap());
            var map = b.newInstance(
                    JavaInternalName.fromClass(TOrderedMap.class),
                    JavaMethodDescriptor.fromConstructorParts(TList.of()));
            return EResult.ok(DynUtil.regToValue(xx, b.code(), map, instanceType));
        }
        return Eval.typecheckConvert(xx, loc, instanceType, argument);
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
