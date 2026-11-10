package compilerxyz.main.eval.dynamic;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactSupport;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.codec.ArtifactDataDefSetFunctionsClassCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

public final class DefSetFunctionsClass {
    public final String binaryName;
    public final JavaClassCompiled compiled;
    public final ArtifactSupport.ArtifactIdHolder artifactIdCell = new ArtifactSupport.ArtifactIdHolder();

    public DefSetFunctionsClass(String binaryName, JavaClassCompiled compiled) {
        this.binaryName = binaryName;
        this.compiled = compiled;
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var fc = MustCast.mustCast(DefSetFunctionsClass.class, self);
            return ArtifactSupport.implExportIndependentArtifact(xx, fc.artifactIdCell, () -> {
                var body = new ArtifactDataDefSetFunctionsClass(
                        fc.binaryName, ArtifactJavaClassCompiled.fromCompiled(fc.compiled));
                return EResult.ok(makeBody.apply(ArtifactDataDefSetFunctionsClassCodec.toValue(body)));
            });
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            if (id.optIsNone()) {
                return EResult.err(loc, "DefSetFunctionsClass requires an artifact id to deserialize");
            }
            var idValue = id.optUnwrap();
            return ArtifactSupport.implImportIndependentArtifact(
                    xx,
                    loc,
                    idValue,
                    data,
                    (raw) -> {
                        ArtifactDataDefSetFunctionsClass body;
                        try {
                            body = ArtifactDataDefSetFunctionsClassCodec.fromValue(raw);
                        } catch (Json.DeserializationException e) {
                            throw new CacheDamaged("DefSetFunctionsClass data: failed to parse "
                                    + "ArtifactDataDefSetFunctionsClass: "
                                    + e.getMessage());
                        }
                        return new Result.Ok<>(body);
                    },
                    (body) -> {
                        var fc = new DefSetFunctionsClass(
                                body.binaryName(), body.compiled().toCompiled());
                        fc.artifactIdCell.set(idValue);
                        ArtifactSupport.ImportIndependentResult.Finalizer fin = (xx2, loc2) -> fc;
                        return new Result.Ok<>(
                                new ArtifactSupport.ImportIndependentResult(Opt.some(fc), new TList<>(), fin));
                    });
        }
    };
}
