package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.BindingId;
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
import compilerxyz.main.eval.aspect.AspectBindViaTarget;
import compilerxyz.main.eval.aspect.AspectConsumeDynamicObject;
import compilerxyz.main.eval.aspect.AspectDynamicFixed;
import compilerxyz.main.eval.aspect.AspectElementUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectFieldUseDynamicDefault;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.CodeDynamicReg;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.dynamic.JavaBytecodeBuilder;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConsumeDynamic;
import compilerxyz.main.gen.GenAspectDynamic;
import compilerxyz.main.gen.GenAspectElementUseDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectFieldUseDynamic;
import compilerxyz.main.gen.GenAspectInitialBind;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenCodegenDescriptors;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactDataSourceInterfaceTypeCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6196L)
public record TypeTypeSourceInterfaceDynamic(Opt<TypeSourceInterfaceDynamic> type) implements Aspect, Type {

    public static final TypeTypeSourceInterfaceDynamic GENERIC = new TypeTypeSourceInterfaceDynamic(Opt.none());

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
        if (type.optIsSome()) return type.optUnwrap().typeDesc();
        return "interface";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectInitialBind.AspectId)) {
            return Opt.some(new AspectInitialBindTypeSourceInterfaceDynamic(this));
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return GenAspectArtifact.getMaybe(xx, TypeForms.constForm(xx, this)).optMap(a -> a);
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return Opt.some(AspectLiftTypeSourceInterfaceDynamic.INSTANCE);
        }
        if (key.equals(GenAspectField.AspectId) && type.optIsSome()) {
            return Opt.some(new AspectFieldTypeSourceInterfaceDynamic(type.optUnwrap()));
        }
        if (key.equals(GenAspectConsumeDynamic.AspectId)) {
            return Opt.some(AspectConsumeDynamicObject.INSTANCE);
        }
        if (key.equals(GenAspectDynamic.AspectId)) {
            return Opt.some(new AspectDynamicFixed(JavaDataDescriptor.fromClass(TypeSourceInterfaceDynamic.class)));
        }
        if (key.equals(GenAspectFieldUseDynamic.AspectId)) {
            return Opt.some(new AspectFieldUseDynamicDefault(this));
        }
        if (key.equals(GenAspectElementUseDynamic.AspectId)) {
            return Opt.some(new AspectElementUseDynamicDefault(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindViaTarget.INSTANCE);
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_TYPE_SOURCE_INTERFACE_DYNAMIC_IDENTITY)
                || key.equals(GenTrivialIdentityAspects.TYPE_IDENTITY)) {
            return Opt.some(this);
        }
        if (type.optIsSome() && key.equals(type.optUnwrap().cell().identity)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectPostDeserialize.AspectId)) {
            return Opt.some(PostDeserializeIdentity.INSTANCE);
        }
        return Opt.none();
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return destType.typeAspect(xx, GenTrivialIdentityAspects.INTERFACE_CELL_IDENTITY)
                        .optIsSome()
                || destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_IDENTITY)
                        .optIsSome();
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.TYPE_IDENTITY).optIsSome()) {
            return DynUtil.consumeThenRestamp(xx, loc, cv, destType);
        }
        if (destType.typeAspect(xx, GenTrivialIdentityAspects.INTERFACE_CELL_IDENTITY)
                .optIsSome()) {
            var sourceRes = DynUtil.materialize(xx, loc, cv);
            return switch (sourceRes) {
                case EResult.Ok<CodeDynamicReg> result -> {
                    var b = new JavaBytecodeBuilder(loc);
                    var out = b.invokeVirtual(
                            GenCodegenDescriptors.TYPE_SOURCE_INTERFACE_DYNAMIC_GET_INTERFACE_CELL,
                            b.reg(result.value()));
                    yield EResult.ok(DynUtil.regToValue(xx, b.code(), out, destType));
                }
                case EResult.Failed<CodeDynamicReg> result -> result.failedReerr();
            };
        }
        return EResult.err(loc, "Cannot cast interface to " + destType.typeDesc());
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        if (cv.value().optIsNone()) {
            return EResult.err(loc, typeDesc() + "::typeCastFrom: no compile-time value");
        }
        var host = MustCast.mustCast(
                TypeSourceInterfaceDynamic.class,
                MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                        .data());
        var entry =
                EvalContext.ExternalEntry.of(xx, new BindingId(), this, new External(new ExternalHost.HostType(host)));
        var b = new JavaBytecodeBuilder(loc);
        var carryRes = b.addCode(loc, cv.code());
        if (carryRes.optIsSome()) return EResult.errs(carryRes.optUnwrap());
        var loaded = b.external(entry);
        return EResult.ok(DynUtil.regToValue(xx, b.code(), loaded, this));
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(
                xx,
                other,
                GenTrivialIdentityAspects.TYPE_TYPE_SOURCE_INTERFACE_DYNAMIC_IDENTITY,
                TypeTypeSourceInterfaceDynamic.class);
        if (oOpt.optIsNone()) {
            return false;
        }
        if (type.optIsSome() && oOpt.optUnwrap().type.optIsSome()) {
            return type.optUnwrap().typeIsEqual(xx, oOpt.optUnwrap().type.optUnwrap());
        }
        return type.optIsNone() && oOpt.optUnwrap().type.optIsNone();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        var constOpt = AspectLookup.getMaybe(
                xx,
                sourceType,
                GenTrivialIdentityAspects.TYPE_TYPE_SOURCE_INTERFACE_CONST_IDENTITY,
                TypeTypeSourceInterfaceConst.class);
        if (constOpt.optIsNone()) return false;
        return type.optIsNone()
                || type.optUnwrap().typeIsEqual(xx, constOpt.optUnwrap().type());
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_INTERFACE_TYPE_DYNAMIC);
    }

    public static final ExporterRootDelegate TYPE_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var tt = MustCast.mustCast(TypeTypeSourceInterfaceDynamic.class, self);
            Opt<Artifact> ifaceArt = Opt.none();
            if (tt.type.optIsSome()) {
                var iRes = Exporters.exportType(xx, loc, tt.type.optUnwrap());
                switch (iRes) {
                    case EResult.Ok<Artifact> result -> ifaceArt = Opt.some(result.value());
                    case EResult.Failed<Artifact> result -> {
                        return result.failedReerr();
                    }
                }
            }
            var body = new ArtifactDataSourceInterfaceType(ifaceArt);
            return EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactDataSourceInterfaceTypeCodec.toValue(body))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactDataSourceInterfaceType body;
            try {
                body = ArtifactDataSourceInterfaceTypeCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged(
                        "TypeTypeSourceInterfaceDynamic data: failed to parse ArtifactDataSourceInterfaceType: "
                                + e.getMessage());
            }
            if (body.interface_().optIsNone()) return EResult.ok(GENERIC);
            var iRes = ArtifactSupport.importArtifact(xx, loc, body.interface_().optUnwrap());
            return switch (iRes) {
                case EResult.Ok<Object> result ->
                    EResult.ok(new TypeTypeSourceInterfaceDynamic(
                            Opt.some(MustCast.mustCast(TypeSourceInterfaceDynamic.class, result.value()))));
                case EResult.Failed<Object> result -> result.failedReerr();
            };
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
