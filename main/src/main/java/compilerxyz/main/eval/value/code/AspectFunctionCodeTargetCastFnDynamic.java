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
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.eresult.TypeEResultDynamic;
import compilerxyz.main.eval.value.source_object.TypeSourceObjectDynamic;
import compilerxyz.main.gen.AspectDynamic;
import compilerxyz.main.gen.AspectFunction;
import compilerxyz.main.gen.AspectType;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenQExprId;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.prelude.util.Opt;
import org.objectweb.asm.tree.LdcInsnNode;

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
        AspectDynamic consume;
        switch (GenAspectDynamic.get(xx, loc, TypeForms.registerForm(xx, destType))) {
            case EResult.Ok<AspectDynamic> result -> consume = result.value();
            case EResult.Failed<AspectDynamic> result -> {
                return result.failedReerr();
            }
        }
        var destDesc = consume.aspectDynamicJvmClass(xx);
        var erb = new Erb(loc);
        if (!destDesc.isReference() || destDesc.value().equals(JvmConstants.DESC_OBJECT.value())) {
            erb.errPush("code.target.cast: destination type " + destType.typeDesc()
                    + " has no distinguishing host class; cast to a concrete object type");
        }
        erb.mustEr(DynUtil.requireBoxedTypeArgument(xx, loc, "code cast target type", destType));
        var selfDynOpt = erb.mustEr(DynUtil.valueReg(xx, loc, self));
        if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
        var locEntry = EvalContext.ExternalEntry.of(
                xx, new BindingId(), GenQExprId.dynamicType(), new External(new ExternalHost.Loc(loc)));
        var b = new JavaBytecodeBuilder(loc);
        var destObjectOpt = AspectLookup.getMaybe(
                xx,
                destType,
                GenTrivialIdentityAspects.TYPE_SOURCE_OBJECT_DYNAMIC_IDENTITY,
                TypeSourceObjectDynamic.class);
        if (destObjectOpt.optIsSome() && destObjectOpt.optUnwrap().set != null) b.defSet(destObjectOpt.optUnwrap().set);
        var selfReg = b.reg(selfDynOpt.optUnwrap());
        var argRes = b.addCode(loc, argument.code());
        if (argRes.optIsSome()) return EResult.errs(argRes.optUnwrap());
        var locReg = b.external(locEntry);
        var classReg = b.ldc(
                new LdcInsnNode(org.objectweb.asm.Type.getType(destDesc.value())),
                JavaDataDescriptor.fromClass(Class.class));
        var out = b.invokeStatic(GenCodegenDescriptors.CODE_CAST_TARGET_CODE, selfReg, locReg, classReg);
        Type resultType = new TypeEResultDynamic<>(destType);
        return EResult.ok(DynUtil.regToValue(b.code(), out, resultType));
    }

    @Override
    public Opt<Type> aspectFunctionExceptionType(ExprContext xx, QExprId loc, CodeValue self) {
        return Opt.none();
    }
}
