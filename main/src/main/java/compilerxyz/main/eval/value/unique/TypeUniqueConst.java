package compilerxyz.main.eval.value.unique;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.CodeValue;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.eval.aspect.Aspect;
import compilerxyz.main.eval.aspect.AspectBindConstValue;
import compilerxyz.main.eval.value.AspectConstDynamicOf;
import compilerxyz.main.eval.value.object.ValueObjectConst;
import compilerxyz.main.gen.GenAspectArtifact;
import compilerxyz.main.gen.GenAspectBind;
import compilerxyz.main.gen.GenAspectConstDynamic;
import compilerxyz.main.gen.GenAspectConstKey;
import compilerxyz.main.gen.GenAspectOperatorEq;
import compilerxyz.main.gen.GenTrivialIdentityAspects;
import compilerxyz.main.gen.Value;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.annotations.BuiltinLight;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinLight(uniqueId = 6148L)
public record TypeUniqueConst() implements Aspect, Type {

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var u = MustCast.mustCast(Unique.class, self);
            return EResult.ok(new Artifact.Inline(makeBody.apply(TypeUniqueDynamic.encodeUnique(u))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            return switch (data) {
                case JsonValueObject json ->
                    switch (TypeUniqueDynamic.decodeUnique(loc, json)) {
                        case EResult.Ok<Unique> result -> EResult.ok(result.value());
                        case EResult.Failed<Unique> result -> result.failedReerr();
                    };
                case JsonValueNull json ->
                    EResult.err(loc, "TypeUniqueConst::exporterRootDelegateSelfFromArtifactData: unexpected " + data);
                case JsonValueBoolean json ->
                    EResult.err(loc, "TypeUniqueConst::exporterRootDelegateSelfFromArtifactData: unexpected " + data);
                case JsonValueNumber json ->
                    EResult.err(loc, "TypeUniqueConst::exporterRootDelegateSelfFromArtifactData: unexpected " + data);
                case JsonValueString json ->
                    EResult.err(loc, "TypeUniqueConst::exporterRootDelegateSelfFromArtifactData: unexpected " + data);
                case JsonValueArray json ->
                    EResult.err(loc, "TypeUniqueConst::exporterRootDelegateSelfFromArtifactData: unexpected " + data);
            };
        }
    };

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
        return "unique_const";
    }

    @Override
    public Opt<Aspect> typeAspect(ExprContext xx, Unique key) {
        if (key.equals(GenAspectConstDynamic.AspectId)) {
            return Opt.some(new AspectConstDynamicOf(this, new TypeUniqueDynamic()));
        }
        if (key.equals(GenTrivialIdentityAspects.TYPE_UNIQUE_CONST_IDENTITY)) {
            return Opt.some(this);
        }
        if (key.equals(GenAspectConstKey.AspectId)) {
            return Opt.some(AspectConstKeyUniqueConst.INSTANCE);
        }
        if (key.equals(GenAspectOperatorEq.AspectId)) {
            return Opt.some(AspectOperatorEqUniqueConst.INSTANCE);
        }
        if (key.equals(GenAspectBind.AspectId)) {
            return Opt.some(AspectBindConstValue.INSTANCE);
        }
        if (key.equals(GenAspectArtifact.AspectId)) {
            return Opt.some(AspectArtifactUniqueConst.INSTANCE);
        }
        return Opt.none();
    }

    static Opt<Unique> extractUnique(CodeValue cv) {
        if (cv.value().optIsNone()) return Opt.none();
        return Opt.some(MustCast.mustCast(
                Unique.class,
                MustCast.mustCast(ValueObjectConst.class, cv.value().optUnwrap())
                        .data()));
    }

    @Override
    public boolean typeIsEqual(ExprContext xx, Type other) {
        return other.typeAspect(xx, GenTrivialIdentityAspects.TYPE_UNIQUE_CONST_IDENTITY)
                .optIsSome();
    }

    @Override
    public boolean typeCanCastFrom(ExprContext xx, QExprId loc, Type sourceType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastFrom(ExprContext xx, QExprId loc, CodeValue cv) {
        throw new UnsupportedOperationException("TypeUniqueConst::typeCastFrom unreachable");
    }

    @Override
    public boolean typeCanCastTo(ExprContext xx, QExprId loc, Type destType) {
        return false;
    }

    @Override
    public EResult<CodeValue> typeCastTo(ExprContext xx, QExprId loc, CodeValue cv, Type destType) {
        throw new UnsupportedOperationException("TypeUniqueConst::typeCastTo unreachable");
    }

    @Override
    public Opt<ArtifactExporter> typeArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.UNIQUE_CONST_TYPE);
    }

    @Override
    public EResult<Type> typeMerge(ExprContext xx, QExprId loc, TList<Type> others) {
        return Type.typeMergeDefault(xx, loc, this, others);
    }
}
