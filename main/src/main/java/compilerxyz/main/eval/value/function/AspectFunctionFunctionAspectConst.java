package compilerxyz.main.eval.value.function;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Eval;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.TypeAspect;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.object.TypeObjectConst;
import compilerxyz.main.eval.value.object.TypeObjectDynamic;
import compilerxyz.main.eval.value.option.TypeOptionDynamic;
import compilerxyz.main.eval.value.source_interface.TypeSourceInterfaceDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.GenType;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionFunctionAspectConst(TypeFunctionAspectConst type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "aspect_lookup: arg has no compile-time value");
        }
        var argVal = argument.value().optUnwrap();
        var partsRes = Eval.recordParts(xx, loc, argVal, 3, "aspect_lookup (subject, aspect_type, xx)");
        if (partsRes.hasErrors()) return partsRes.reerr();
        var parts = partsRes.requireValue("aspect_lookup parts");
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
        Opt<TypeAspect> aspTaOpt = Opt.none();
        var objectConst = AspectLookup.getMaybe(
                xx, aspectType, GenTrivialIdentityAspects.TYPE_OBJECT_CONST_IDENTITY, TypeObjectConst.class);
        if (objectConst.optIsSome()) aspTaOpt = Opt.some(objectConst.optUnwrap());
        var objectDynamic = AspectLookup.getMaybe(
                xx, aspectType, GenTrivialIdentityAspects.TYPE_OBJECT_DYNAMIC_IDENTITY, TypeObjectDynamic.class);
        if (objectDynamic.optIsSome()) aspTaOpt = Opt.some(objectDynamic.optUnwrap());
        var siOpt = AspectLookup.getMaybe(
                xx,
                aspectType,
                GenTrivialIdentityAspects.TYPE_SOURCE_INTERFACE_DYNAMIC_IDENTITY,
                TypeSourceInterfaceDynamic.class);
        if (siOpt.optIsSome()) {
            if (!siOpt.optUnwrap().cell().isAspect()) {
                return EResult.err(loc, "aspect_lookup: interface is not an aspect (set_is_aspect was not called)");
            }
            aspTaOpt = Opt.some(siOpt.optUnwrap());
        }
        if (aspTaOpt.optIsNone()) {
            return EResult.err(
                    loc, "aspect_lookup: aspect_type must implement TypeAspect, got " + aspectType.typeDesc());
        }
        var auq = aspTaOpt.optUnwrap().typeAspectId();

        var anyDyn = GenType.dynamicType();
        var subjectConvertedRes = Eval.typecheckConvert(xx, loc, anyDyn, subjectCv);
        EResult<CodeDynamicReg> subjectDynRes = subjectConvertedRes.hasErrors()
                ? subjectConvertedRes.reerr()
                : DynUtil.materialize(xx, loc, subjectConvertedRes.requireValue("aspect_lookup subject convert"));
        var xxDynRes = DynUtil.valueReg(xx, loc, xxCv);
        if (subjectDynRes.hasErrors() || xxDynRes.hasErrors()) return EResult.errsOf(subjectDynRes, xxDynRes);

        var uniqueEntry =
                EvalContext.ExternalEntry.of(xx, new BindingId(), type, new External(new ExternalHost.Id(auq)));

        var b = new JavaBytecodeBuilder(loc);
        var argumentAdd = b.addCode(loc, argument.code());
        if (argumentAdd.optIsSome()) return EResult.errs(argumentAdd.optUnwrap());
        var subject = b.reg(subjectDynRes.requireValue("aspect_lookup subject toDynamic"));
        var xxReg = b.reg(xxDynRes.requireValue("xxDyn"));
        var uniqueLoad = b.external(uniqueEntry);
        var out = b.invokeInterface(
                TypeFunctionAspectConst.INTNAME_TYPE,
                "typeAspect",
                TypeFunctionAspectConst.DESC_TYPE_ASPECT,
                subject,
                xxReg,
                uniqueLoad);
        return EResult.ok(DynUtil.regToValue(b.code(), out, new TypeOptionDynamic(aspTaOpt.optUnwrap())));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
