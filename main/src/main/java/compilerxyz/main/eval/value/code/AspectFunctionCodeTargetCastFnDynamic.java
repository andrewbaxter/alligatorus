package compilerxyz.main.eval.value.code;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.eresult.TypeEResultDynamic;
import compilerxyz.main.eval.value.source_object.TypeSourceObjectDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.AspectType;
import compilerxyz.main.gen.GenAspectDynamicDependency;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;

public record AspectFunctionCodeTargetCastFnDynamic(TypeCodeTargetCastFnDynamic type) implements AspectFunction {

    @Override
    public EResult<CodeValue> aspectFunctionCall(ExprContext xx, QExprId loc, CodeValue self, CodeValue argument) {
        if (argument.value().optIsNone()) {
            return EResult.err(loc, "code.target.cast: argument must be a compile-time type");
        }
        var argValue = argument.value().optUnwrap();
        AspectType aspectType;
        switch (GenAspectType.get(xx, loc, argValue.valueType())) {
            case EResult.Ok<AspectType> result -> aspectType = result.value();
            case EResult.Failed<AspectType> result -> {
                return result.failedReerr();
            }
        }
        var destType = aspectType.aspectTypeType(argValue);
        var erb = new Erb(loc);
        var objectType = TypeForms.registerForm(xx, destType)
                .typeAspect(xx, GenTrivialIdentityAspects.TYPE_SOURCE_OBJECT_DYNAMIC_IDENTITY);
        if (objectType.optIsNone()) {
            erb.errPush("code.target.cast: destination type " + destType.typeDesc()
                    + " is not an object type; a code cast names the object type of the target's code");
        }
        var selfDynOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var tag = MustCast.mustCast(TypeSourceObjectDynamic.class, objectType.optUnwrap()).identity;
        var locEntry = EvalContext.ExternalEntry.of(
                xx, new BindingId(), GenQExprId.dynamicType(), new External(new ExternalHost.Loc(loc)));
        var tagEntry = EvalContext.ExternalEntry.of(
                xx, new BindingId(), Unique.dynamicType(), new External(new ExternalHost.Id(tag)));
        var b = new JavaBytecodeBuilder(loc);
        var dependency = GenAspectDynamicDependency.getMaybe(xx, destType);
        if (dependency.optIsSome()) {
            var depRes = b.addCode(loc, dependency.optUnwrap().aspectDynamicDependencyCode(xx, loc));
            if (depRes.optIsSome()) return EResult.errs(depRes.optUnwrap());
        }
        var selfReg = b.reg(selfDynOpt.optUnwrap());
        var argRes = b.addCode(loc, argument.code());
        if (argRes.optIsSome()) return EResult.errs(argRes.optUnwrap());
        var locReg = b.external(locEntry);
        var tagReg = b.external(tagEntry);
        var descReg = b.constString(destType.typeDesc());
        var out = b.invokeStatic(GenCodegenDescriptors.CODE_CAST_TARGET_CODE, selfReg, locReg, tagReg, descReg);
        Type resultType = new TypeEResultDynamic<>(destType);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), out, resultType));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
