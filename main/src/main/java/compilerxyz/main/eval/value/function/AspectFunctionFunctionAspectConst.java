package compilerxyz.main.eval.value.function;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.option.TypeOptionDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectAspect;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record AspectFunctionFunctionAspectConst(TypeFunctionAspectConst type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "aspect_lookup: arg has no compile-time value");
        }
        var argVal = argument.value().optUnwrap();
        TList<CodeValue> parts;
        switch (Eval.recordParts(xx, loc, argVal, 3, "aspect_lookup (subject, aspect_type, xx)")) {
            case EResult.Ok<TList<CodeValue>> result -> parts = result.value();
            case EResult.Failed<TList<CodeValue>> result -> {
                return result.failedReerr();
            }
        }
        var subjectCv = parts.get(0);
        var aspectTypeCv = parts.get(1);
        var xxCv = parts.get(2);

        if (aspectTypeCv.value().optIsNone()) {
            return EResult.err(loc, "aspect_lookup: aspect_type has no compile-time value");
        }
        var aspectTypeValue = aspectTypeCv.value().optUnwrap();
        var atAspectOpt = GenAspectType.getMaybe(xx, aspectTypeValue.valueType());
        if (atAspectOpt.optIsNone()) {
            return EResult.err(
                    loc,
                    "aspect_lookup: aspect_type is not a type value: "
                            + aspectTypeValue.valueType().typeDesc());
        }
        var aspectType = atAspectOpt.optUnwrap().aspectTypeType(aspectTypeValue);
        var aspectOpt = GenAspectAspect.getMaybe(xx, aspectType);
        if (aspectOpt.optIsNone()) {
            return EResult.err(loc, "aspect_lookup: aspect_type is not an aspect, got " + aspectType.typeDesc());
        }
        var auq = aspectOpt.optUnwrap().aspectAspectId();

        var anyDyn = GenType.dynamicType();
        var erb = new Erb(loc);
        var subjectConvertedOpt = erb.mustEr(Eval.typecheckConvert(xx, loc, anyDyn, subjectCv));
        var subjectDynOpt = subjectConvertedOpt.optIsSome()
                ? erb.mustEr(DynUtil.materialize(xx, loc, subjectConvertedOpt.optUnwrap()))
                : Opt.<CodeDynamicReg>none();
        var xxDynOpt = erb.mustEr(DynUtil.valueReg(xx, loc, xxCv));
        if (subjectDynOpt.optIsNone() || xxDynOpt.optIsNone()) return erb.failed();

        var uniqueEntry =
                EvalContext.ExternalEntry.of(xx, new BindingId(), type, new External(new ExternalHost.Id(auq)));

        var b = new JavaBytecodeBuilder(loc);
        var argumentAdd = b.addCode(loc, argument.code());
        if (argumentAdd.optIsSome()) return EResult.errs(argumentAdd.optUnwrap());
        var subject = b.reg(subjectDynOpt.optUnwrap());
        var xxReg = b.reg(xxDynOpt.optUnwrap());
        var uniqueLoad = b.external(uniqueEntry);
        var out = b.invokeInterface(
                TypeFunctionAspectConst.INTNAME_TYPE,
                "typeAspect",
                TypeFunctionAspectConst.DESC_TYPE_ASPECT,
                subject,
                xxReg,
                uniqueLoad);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, new TypeOptionDynamic(aspectType)));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
