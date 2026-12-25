package compilerxyz.main.eval.builtin;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.codec.ExecNixpkgsCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.util.function.Function;

@BuiltinFull(uniqueId = 6615L, exporter = "EXEC_NIXPKGS")
@BuiltinPath("types.exec_nixpkgs")
public record ExecNixpkgs(String url, String sha256, TList<String> packages) implements SafeJsonSerializable {
    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            return EResult.ok(new Artifact.Inline(
                    makeBody.apply(ExecNixpkgsCodec.toValue(MustCast.mustCast(ExecNixpkgs.class, self)))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            try {
                return EResult.ok(ExecNixpkgsCodec.fromValue(data));
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("exec_nixpkgs data: failed to parse: " + e.getMessage());
            }
        }
    };

    public String execNixpkgsKey() {
        var sb = new StringBuilder(url).append('\n').append(sha256);
        for (var name : packages) sb.append('\n').append(name);
        return sb.toString();
    }
}
