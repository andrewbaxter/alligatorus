package compilerxyz.main.eval.value.short_;

import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.NumericKind;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindDynamicDefault;
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectDynamicFixed;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectFieldUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectSetDynamicDefault;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaInternalName;
import compilerxyz.main.eval.value.AspectDynamicConstOf;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.numeric.AspectConsumeDynamicJvmShortBoxed;
import compilerxyz.main.eval.value.numeric.Numerics;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectBindDynamic;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectDynamicConst;
import compilerxyz.main.gen.GenAspectDynamicUnboxed;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenAspectSet;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

@BuiltinLight(uniqueId = 6169L)
@BuiltinPath("types.short_box")
public record TypeShortDynamicBox() implements Aspect, Type {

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
        return "dynamic short";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectDynamicConst.AspectId)) {
            return Opt.some(new AspectDynamicConstOf(new TypeShortConst()));
        }
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindShortDynamicBox(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_SHORT_DYNAMIC_BOX_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return Opt.some(AspectLiftShortDynamic.INSTANCE);
        }
        if (key.equals(GenAspectSet.AspectId)) {
            return Opt.some(AspectSetDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(AspectFieldShortDynamicBox.INSTANCE);
        }
        if (key.equals(GenAspectDynamicUnboxed.AspectId)) {
            return Opt.some(AspectDynamicUnboxedShortDynamicBox.INSTANCE);
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(AspectConsumeDynamicJvmShortBoxed.INSTANCE);
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicFixed(
                    JavaDataDescriptor.fromInternalName(JavaInternalName.fromClass(Short.class))));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicDefault(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectBindDynamic.AspectId)) {
            return Opt.some(AspectBindDynamicDefault.INSTANCE);
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }
        if (key.equals(GenAspectPostDeserialize.AspectId)) {
            return Opt.some(PostDeserializeIdentity.INSTANCE);
        }
        return Opt.none();
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_SHORT_DYNAMIC_BOX_IDENTITY)
                .optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return Numerics.castableFrom(xx, NumericKind.SHORT, sourceType);
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_SHORT_DYNAMIC_BOX_IDENTITY)
                        .optIsSome()
                || Numerics.castableTo(xx, NumericKind.SHORT, destType);
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        CodeValue unboxedCast;
        switch (Numerics.castTo(xx, loc, cv, NumericKind.SHORT, new TypeShortDynamic())) {
            case EResult.Ok<CodeValue> result -> unboxedCast = result.value();
            case EResult.Failed<CodeValue> result -> {
                return result.failedReerr();
            }
        }
        CodeDynamicReg castDyn;
        switch (DynUtil.valueReg(xx, loc, unboxedCast)) {
            case EResult.Ok<CodeDynamicReg> result -> castDyn = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var boxed = Numerics.box(b, NumericKind.SHORT, b.reg(castDyn));
        return EResult.ok(DynUtil.regToValue(xx, b.code(), boxed, this));
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_SHORT_DYNAMIC_BOX_IDENTITY)
                .optIsSome()) return EResult.ok(cv);
        CodeDynamicReg self;
        switch (DynUtil.valueReg(xx, loc, cv)) {
            case EResult.Ok<CodeDynamicReg> result -> self = result.value();
            case EResult.Failed<CodeDynamicReg> result -> {
                return result.failedReerr();
            }
        }
        var b = new JavaBytecodeBuilder(loc);
        var raw = Numerics.unbox(b, NumericKind.SHORT, b.reg(self));
        var unboxed = DynUtil.regToValue(xx, b.code(), raw, new TypeShortDynamic());
        var kkOpt = Numerics.kindOf(xx, destType);
        if (kkOpt.optIsSome()) {
            return Numerics.castTo(xx, loc, unboxed, kkOpt.optUnwrap(), destType);
        }
        return EResult.err(loc, "TypeShortDynamicBox::typeCastTo: destination is not numeric");
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SHORT_DYNAMIC_BOX);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
