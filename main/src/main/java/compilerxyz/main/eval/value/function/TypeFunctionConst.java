package compilerxyz.main.eval.value.function;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.dynamic.JavaMethodDescriptor;
import compilerxyz.main.eval.dynamic.JvmSort;
import compilerxyz.main.gen.GenAspectFunction;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectRecord;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinLight(uniqueId = 6110L)
public record TypeFunctionConst(
        TList<FunctionParam> params,
        Opt<Type> ret,
        JavaInternalName klass,
        String methodName,
        boolean needsEvalContext,
        boolean needsCallSite)
        implements Aspect, Type {

    public Type arg() {
        return FunctionParam.argType(params);
    }

    public static EResult<JavaMethodDescriptor> descriptorFor(
            ExprContext xx, Type arg, Opt<Type> ret, boolean needsEvalContext, boolean needsCallSite) {
        var argDescs = new TList<JavaDataDescriptor>();
        if (needsEvalContext) argDescs.add(JavaDataDescriptor.fromClass(EvalContext.class));
        if (needsCallSite) argDescs.add(JavaDataDescriptor.fromClass(QExprId.class));
        var recordOpt = GenAspectRecord.getMaybe(xx, arg);
        if (recordOpt.optIsSome()) {
            for (var entry : recordOpt.optUnwrap().aspectRecordFieldTypes().entrySet()) {
                argDescs.add(JvmSort.descriptor(xx, entry.getValue()));
            }
        } else {
            argDescs.add(JvmSort.descriptor(xx, arg));
        }
        JavaDataDescriptor retDesc;
        if (ret.optIsSome()) {
            retDesc = JvmSort.descriptor(xx, ret.optUnwrap());
        } else {
            retDesc = JavaDataDescriptor.DESC_VOID;
        }
        return EResult.ok(JavaMethodDescriptor.fromParts(retDesc, argDescs));
    }

    @Override
    public Type typeUnderlying(ExprContext xx) {
        return this;
    }

    @Override
    public Value typeValueOfUnderlying(ExprContext xx, Value underlying) {
        return underlying;
    }

    @Override
    public String typeDesc() {
        return "dynamic func";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataFunctionConst(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_FUNCTION_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectFunction.AspectId)) {
            return Opt.some(new AspectFunctionFunctionConst(this));
        }
        return Opt.none();
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastFrom unreachable (typeCanCastFrom returned false)");
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(
                xx, other, GenTrivialIdentityAspects.TYPE_FUNCTION_CONST_IDENTITY, TypeFunctionConst.class);
        return oOpt.optIsSome()
                && paramsEqual(xx, params, oOpt.optUnwrap().params)
                && retEqual(xx, ret, oOpt.optUnwrap().ret)
                && klass.equals(oOpt.optUnwrap().klass)
                && methodName.equals(oOpt.optUnwrap().methodName)
                && needsEvalContext == oOpt.optUnwrap().needsEvalContext
                && needsCallSite == oOpt.optUnwrap().needsCallSite;
    }

    static boolean paramsEqual(ExprContext xx, TList<FunctionParam> a, TList<FunctionParam> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).name().equals(b.get(i).name())) return false;
            if (!a.get(i).type().typeIsEqual(xx, b.get(i).type())) return false;
        }
        return true;
    }

    public static boolean retEqual(ExprContext xx, Opt<Type> a, Opt<Type> b) {
        if (a.optIsSome() && b.optIsSome()) {
            return a.optUnwrap().typeIsEqual(xx, b.optUnwrap());
        }
        return a.optIsNone() && b.optIsNone();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return false;
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastTo unreachable (typeCanCastTo returned false)");
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.none();
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
