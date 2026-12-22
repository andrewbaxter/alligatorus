package compilerxyz.main.eval.value.source_record;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindConstValue;
import compilerxyz.main.eval.aspect.AspectLookup;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.eval.value.AspectConstDynamicOf;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectField;
import compilerxyz.main.gen.GenAspectLift;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactSourceRecordConstTypeCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6606L)
public record TypeSourceRecordConst(TypeSourceRecordDynamic dynamic) implements Aspect, Type {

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
        return "const " + dynamic.typeDesc();
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicOf(this, dynamic));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_SOURCE_RECORD_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectField.AspectId)) {
            return Opt.some(new AspectFieldSourceRecordConst(this));
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindConstValue.INSTANCE);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return dynamic.composite.optMap(composite -> new AspectArtifactSourceRecordConst(composite));
        }
        if (key.equals(GenAspectLift.AspectId)) {
            return GenAspectLift.getMaybe(xx, dynamic).optMap(a -> a);
        }
        if (key.equals(GenAspectPostDeserialize.AspectId)) {
            return Opt.some(PostDeserializeIdentity.INSTANCE);
        }
        return Opt.none();
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var oOpt = AspectLookup.getMaybe(
                xx, other, GenTrivialIdentityAspects.TYPE_SOURCE_RECORD_CONST_IDENTITY, TypeSourceRecordConst.class);
        return oOpt.optIsSome() && dynamic.typeIsEqual(xx, oOpt.optUnwrap().dynamic);
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        throw new UnsupportedOperationException(
                getClass().getSimpleName() + "::typeCastFrom unreachable (typeCanCastFrom returned false)");
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return dynamic.typeCanCastTo(xx, loc, destType);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        return switch (new ConvertSourceRecordConst(this).convertToDynamic(xx, loc, cv)) {
            case EResult.Ok<CodeValue> result -> dynamic.typeCastTo(xx, loc, result.value(), destType);
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_RECORD_CONST_TYPE);
    }

    public static final ExporterRootDelegate TYPE_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var type = MustCast.mustCast(TypeSourceRecordConst.class, self);
            return switch (Exporters.exportType(xx, loc, type.dynamic)) {
                case EResult.Ok<Artifact> result ->
                    EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactSourceRecordConstTypeCodec.toValue(
                            new ArtifactSourceRecordConstType(result.value())))));
                case EResult.Failed<Artifact> result -> result.failedReerr();
            };
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactSourceRecordConstType body;
            try {
                body = ArtifactSourceRecordConstTypeCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged(
                        "TypeSourceRecordConst data: failed to parse ArtifactSourceRecordConstType: " + e.getMessage());
            }
            return switch (ArtifactSupport.importArtifact(xx, loc, body.record())) {
                case EResult.Ok<Object> result ->
                    EResult.ok(new TypeSourceRecordConst(
                            MustCast.mustCast(TypeSourceRecordDynamic.class, result.value())));
                case EResult.Failed<Object> result -> result.failedReerr();
            };
        }
    };

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
