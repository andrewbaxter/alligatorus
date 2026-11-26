package compilerxyz.main.eval.value.numeric;

import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectNumericDynamic;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionNumericConvertDynamic(TypeNumericConvertDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, type.typeDesc() + ": the argument must be a numeric type");
        }
        var argValue = argument.value().optUnwrap();
        var aspectTypeOpt = GenAspectType.getMaybe(xx, argValue.valueType());
        if (aspectTypeOpt.optIsNone()) {
            return EResult.err(
                    loc,
                    type.typeDesc() + ": the argument must be a numeric type, not a value of "
                            + argValue.valueType().typeDesc());
        }
        var dest = aspectTypeOpt.optUnwrap().aspectTypeType(argValue);
        if (!Numerics.isDynamicNumeric(xx, dest)) {
            return EResult.err(loc, type.typeDesc() + ": " + dest.typeDesc() + " is not a numeric type");
        }
        var from = type.kind();
        var to = GenAspectNumericDynamic.getMaybe(xx, dest).optUnwrap().aspectNumericDynamicKind(xx);
        boolean applies =
                switch (type.conversion()) {
                    case WRAP -> to.integral();
                    case TO_FLOAT -> !to.integral();
                    case TRUNC -> to.integral();
                };
        if (!applies) {
            return EResult.err(loc, type.typeDesc() + ": does not convert to " + dest.typeDesc());
        }
        CodeDynamicReg selfDyn;
        switch (DynUtil.valueReg(xx, loc, self)) {
            case EResult.Ok<CodeDynamicReg> result -> selfDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var selfReg = b.reg(selfDyn);
        var argCode = b.addCode(loc, argument.code());
        if (argCode.optIsSome()) return EResult.errs(argCode.optUnwrap());
        var out = Numerics.convert(b, from, to, selfReg);
        return EResult.ok(DynUtil.regToValue(b.code(), out, dest));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
