package compilerxyz.main.eval.value.code;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.Code;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalContext;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.External;
import compilerxyz.main.eval.ExternalHost;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectConsumeDynamicObject;
import compilerxyz.main.eval.aspect.AspectDynamicFixed;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectUnion;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinPath("types.code")
@BuiltinLight(uniqueId = 6300L)
public record TypeCodeDynamic() implements Aspect, Type {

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
        return "code";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindCodeDynamic(this));
        }
        if (key.equals(GenAspectUnion.AspectId)) {
            return Opt.some(AspectUnionCodeDynamic.INSTANCE);
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicCodeDynamic(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return Opt.some(AspectLiftCodeDynamic.INSTANCE);
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(AspectConsumeDynamicObject.INSTANCE);
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicFixed(JavaDataDescriptor.fromClass(Code.class)));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_CODE_DYNAMIC_IDENTITY)
                || key.equals(GenTrivialIdentityAspects.CODE_IDENTITY)) {
            return Opt.some(this);
        }
        return Opt.none();
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.CODE_DYNAMIC);
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_CODE_DYNAMIC_IDENTITY)
                .optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return sourceType
                        .typeAspect(xx, GenTrivialIdentityAspects.CODE_IDENTITY)
                        .optIsSome()
                || sourceType
                        .typeAspect(xx, GenTrivialIdentityAspects.TYPE_CODE_CONST_IDENTITY)
                        .optIsSome();
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, "TypeCodeDynamic::typeCastFrom: CodeValue has no value");
        }
        var value = cv.value().optUnwrap();
        if (value.valueType()
                .typeAspect(xx, GenTrivialIdentityAspects.TYPE_CODE_CONST_IDENTITY)
                .optIsNone()) {
            return EResult.ok(cv);
        }
        var codeObj = MustCast.mustCast(
                Code.class, MustCast.mustCast(ValueObjectConst.class, value).data());
        var entry =
                EvalContext.ExternalEntry.of(xx, new BindingId(), this, new External(new ExternalHost.Data(codeObj)));
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var loaded = b.external(entry);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), loaded, this));
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastTo unreachable (typeCanCastTo returned false)");
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
