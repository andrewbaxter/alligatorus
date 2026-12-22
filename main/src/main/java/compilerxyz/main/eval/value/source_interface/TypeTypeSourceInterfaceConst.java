package compilerxyz.main.eval.value.source_interface;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactExporterHostType;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.EvalOutcome;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectArtifactObjectConst;
import compilerxyz.main.eval.aspect.AspectBindConstValue;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.AspectTypeObjectConstData;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.dynamic.DynUtil;
import compilerxyz.main.eval.value.AspectConstDynamicOf;
import compilerxyz.main.eval.value.AspectMetadataTypeOfType;
import compilerxyz.main.eval.value.TypeForms;
import compilerxyz.main.eval.value.TypeOfTypeCast;
import compilerxyz.main.eval.value.object.TypeObjectConst;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectMetadata;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenAspectType;
import compilerxyz.main.gen.GenInterfaceCell;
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

@BuiltinLight(uniqueId = 6558L)
public record TypeTypeSourceInterfaceConst(TypeSourceInterfaceDynamic type) implements Aspect, Type {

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
        return type.typeDesc();
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicOf(this, new TypeTypeSourceInterfaceDynamic(Opt.some(type))));
        }
        if (key.equals(GenAspectType.AspectId)) {
            return Opt.some(AspectTypeObjectConstData.INSTANCE);
        }
        if (key.equals(GenAspectMetadata.AspectId)) {
            return Opt.some(new AspectMetadataTypeOfType(typeDesc(), type));
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldTypeSourceInterfaceDynamic(type));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindConstValue.INSTANCE);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(new AspectArtifactObjectConst(ArtifactExporterHostType.INSTANCE));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_TYPE_SOURCE_INTERFACE_CONST_IDENTITY)
                || key.equals(GenTrivialIdentityAspects.TYPE_IDENTITY)
                || key.equals(type.cell().identity)) {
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
                || TypeOfTypeCast.canCastTo(xx, destType);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        if (TypeOfTypeCast.canCastTo(xx, destType)) {
            return TypeOfTypeCast.castTo(xx, loc, cv, destType, type);
        }
        var cellCv = new CodeValue(
                cv.code(),
                EvalOutcome.ofValue(
                        new ValueObjectConst(TypeForms.constForm(xx, GenInterfaceCell.dynamicType()), type.cell())));
        if (AspectLookup.getMaybe(
                        xx, destType, GenTrivialIdentityAspects.TYPE_OBJECT_CONST_IDENTITY, TypeObjectConst.class)
                .optIsSome()) {
            return EResult.ok(cellCv);
        }
        return DynUtil.consumeThenRestamp(xx, loc, cellCv, destType);
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastFrom unreachable (typeCanCastFrom returned false)");
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(
                xx,
                other,
                GenTrivialIdentityAspects.TYPE_TYPE_SOURCE_INTERFACE_CONST_IDENTITY,
                TypeTypeSourceInterfaceConst.class);
        return oOpt.optIsSome() && type.typeIsEqual(xx, oOpt.optUnwrap().type);
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return false;
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_INTERFACE_TYPE_CONST);
    }

    public static final ExporterRootDelegate TYPE_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var tt = MustCast.mustCast(TypeTypeSourceInterfaceConst.class, self);
            var iRes = Exporters.exportType(xx, loc, tt.type);
            return switch (iRes) {
                case EResult.Ok<Artifact> result ->
                    EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactDataSourceInterfaceTypeCodec.toValue(
                            new ArtifactDataSourceInterfaceType(Opt.some(result.value()))))));
                case EResult.Failed<Artifact> result -> result.failedReerr();
            };
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactDataSourceInterfaceType body;
            try {
                body = ArtifactDataSourceInterfaceTypeCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged(
                        "TypeTypeSourceInterfaceConst data: failed to parse ArtifactDataSourceInterfaceType: "
                                + e.getMessage());
            }
            if (body.interface_().optIsNone()) {
                return EResult.err(loc, "TypeTypeSourceInterfaceConst data: missing interface");
            }
            var iRes = ArtifactSupport.importArtifact(xx, loc, body.interface_().optUnwrap());
            return switch (iRes) {
                case EResult.Ok<Object> result ->
                    EResult.ok(new TypeTypeSourceInterfaceConst(
                            MustCast.mustCast(TypeSourceInterfaceDynamic.class, result.value())));
                case EResult.Failed<Object> result -> result.failedReerr();
            };
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
