package compilerxyz.main.eval.value.source_union;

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
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindConstValue;
import compilerxyz.main.eval.aspect.PostDeserializeIdentity;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectPostDeserialize;
import compilerxyz.main.gen.GenAspectUnion;
import compilerxyz.main.gen.GenAspectUnionConst;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactSourceUnionConstTypeCodec;
import compilerxyz.main.gen.codec.ArtifactSourceUnionValueCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6029L)
public final class TypeSourceUnionConst implements Aspect, Type {

    public final TypeSourceUnionDynamic union;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public TypeSourceUnionConst(TypeSourceUnionDynamic union) {
        this.union = union;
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
        return "const " + union.typeDesc();
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicSourceUnionConst(this));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_SOURCE_UNION_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectUnionConst.AspectId)) {
            return Opt.some(new AspectUnionConstSourceUnionConst(this));
        }
        if (key.equals(GenAspectUnion.AspectId)) {
            return Opt.some(GenAspectUnion.getMaybe(xx, union).optUnwrap());
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindConstValue.INSTANCE);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(new AspectArtifactSourceUnionConst(this));
        }
        if (key.equals(GenAspectPostDeserialize.AspectId)) {
            return Opt.some(PostDeserializeIdentity.INSTANCE);
        }
        return Opt.none();
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.err(loc, "TypeSourceUnionConst data is exported through its type");
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactSourceUnionValue body;
            try {
                body = ArtifactSourceUnionValueCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged(
                        "TypeSourceUnionConst data: failed to parse ArtifactSourceUnionValue: " + e.getMessage());
            }
            var erb = new Erb(loc);
            var unionAny = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.union()));
            var payloadOpt = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.payload()));
            if (!erb.errors().isEmpty()) return EResult.errs(erb.errors());
            var union = MustCast.mustCast(TypeSourceUnionDynamic.class, unionAny.optUnwrap());
            if (body.variantIndex() < 0 || body.variantIndex() >= union.variants.size()) {
                return EResult.err(
                        loc, "TypeSourceUnionConst data: variant index " + body.variantIndex() + " out of range");
            }
            var constructorOpt = erb.mustEr(union.constructor(xx, loc));
            if (constructorOpt.optIsNone()) return erb.failed();
            return EResult.ok(
                    constructorOpt.optUnwrap().sourceUnionConstructorNew(body.variantIndex(), payloadOpt.optUnwrap()));
        }
    };

    public static final ExporterRootDelegate TYPE_DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var t = MustCast.mustCast(TypeSourceUnionConst.class, self);
            return ArtifactSupport.implExportIndependentArtifact(xx, t.artifactIdCell, () -> {
                var unionArtRes = Exporters.exportType(xx, loc, t.union);
                return switch (unionArtRes) {
                    case EResult.Ok<Artifact> result ->
                        EResult.ok(makeBody.apply(ArtifactSourceUnionConstTypeCodec.toValue(
                                new ArtifactSourceUnionConstType(result.value()))));
                    case EResult.Failed<Artifact> result -> result.failedReerr();
                };
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "TypeSourceUnionConst requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactSourceUnionConstType body;
                        try {
                            body = ArtifactSourceUnionConstTypeCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged("TypeSourceUnionConst data: failed to parse "
                                    + "ArtifactSourceUnionConstType: " + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var deps = new TList<Artifact>();
                        deps.add(body.union());
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> {
                            var unionRes =
                                    ArtifactSupport.independentFinalizeImportTypeArtifact(xx2, loc2, body.union());
                            var out = new TypeSourceUnionConst(MustCast.mustCast(
                                    TypeSourceUnionDynamic.class,
                                    switch (unionRes) {
                                        case EResult.Ok<Type> result -> result.value();
                                        case EResult.Failed<Type> result ->
                                            throw new IllegalStateException(
                                                    "TypeSourceUnionConst::finalizer union: " + result.failedErrors());
                                    }));
                            out.artifactIdCell.set(idValue);
                            return out;
                        };
                        return new Result.Ok<>(new ArtifactSupport.ImportIndependentResult(Opt.none(), deps, fin));
                    });
        }
    };

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        var someOpt = other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_SOURCE_UNION_CONST_IDENTITY);
        if (someOpt.optIsNone()) return false;
        var o = MustCast.mustCast(TypeSourceUnionConst.class, someOpt.optUnwrap());
        return union.typeIsEqual(xx, o.union);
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
        return union.typeCanCastTo(xx, loc, destType);
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        var dynamicRes = new ConvertSourceUnionConst(this).convertToDynamic(xx, loc, cv);
        return switch (dynamicRes) {
            case EResult.Ok<CodeValue> result -> union.typeCastTo(xx, loc, result.value(), destType);
            case EResult.Failed<CodeValue> result -> result.failedReerr();
        };
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.SOURCE_UNION_CONST_TYPE);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
