package compilerxyz.main.eval.value.object;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactExporter;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRoot;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.artifact.Exporters;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.Erb;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.Type;
import compilerxyz.main.gen.GenType;
import compilerxyz.main.gen.Value;
import compilerxyz.main.gen.codec.ArtifactValueObjectConstCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import java.util.function.Function;

@BuiltinFull(uniqueId = 6213L, lift = false)
@BuiltinPath("types.value_object_const")
public record ValueObjectConst(Type type, Object data, Opt<QExprId> origin) implements Value {
    public ValueObjectConst(Type type, Object data) {
        this(type, data, Opt.none());
    }

    @Override
    public Type valueType() {
        return type;
    }

    public static Type plainTypeType() {
        return ((TypeObjectDynamic) GenType.dynamicType()).pairedConst();
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var voc = MustCast.mustCast(ValueObjectConst.class, self);
            var erb = new Erb(loc);
            var typeOpt = erb.mustEr(Exporters.exportType(xx, loc, voc.type()));
            var dataOpt = erb.mustEr(Exporters.exportData(xx, loc, voc.type(), voc.data()));
            if (typeOpt.optIsNone() || dataOpt.optIsNone()) return erb.failed();
            var body = new ArtifactValueObjectConst(
                    typeOpt.optUnwrap(),
                    dataOpt.optUnwrap(),
                    voc.origin().optMap(ArtifactExpr.ArtifactQExprId::fromQExprId));
            return EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactValueObjectConstCodec.toValue(body))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactValueObjectConst body;
            try {
                body = ArtifactValueObjectConstCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged(
                        "ValueObjectConst data: failed to parse ArtifactValueObjectConst: " + e.getMessage());
            }
            var erb = new Erb(loc);
            var typeOpt = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.type()));
            var dataOpt = erb.mustEr(ArtifactSupport.importArtifact(xx, loc, body.data()));
            if (typeOpt.optIsNone() || dataOpt.optIsNone()) return erb.failed();
            return EResult.ok(new ValueObjectConst(
                    MustCast.mustCast(Type.class, typeOpt.optUnwrap()),
                    dataOpt.optUnwrap(),
                    body.origin().optMap(ArtifactExpr.ArtifactQExprId::toQExprId)));
        }
    };

    @Override
    public Opt<ArtifactExporter> valueArtifactExporter(ExprContext xx) {
        return Opt.some(ExporterRoot.OBJECT_CONST);
    }

    @Override
    public Value valueUnderlying() {
        return this;
    }
}
