package compilerxyz.main.eval.builtin;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.gen.codec.ArtifactDirHtmlCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.util.Base64;
import java.util.function.Function;

@BuiltinFull(uniqueId = 6617L, exporter = "DIR_HTML")
@BuiltinPath("types.dir_html")
public record DirHtml(TOrderedMap<String, byte[]> files) {

    public static ArtifactDirHtml toArtifactDirHtml(DirHtml dir) {
        var entries = new TList<ArtifactDirHtml.Entry>(dir.files().size());
        for (var entry : dir.files().entrySet()) {
            entries.add(new ArtifactDirHtml.Entry(
                    entry.getKey(), Base64.getEncoder().encodeToString(entry.getValue())));
        }
        return new ArtifactDirHtml(entries);
    }

    public static DirHtml fromArtifactDirHtml(ArtifactDirHtml body) {
        var files = new TOrderedMap<String, byte[]>();
        for (var entry : body.entries()) {
            files.put(entry.path(), Base64.getDecoder().decode(entry.bytesBase64()));
        }
        return new DirHtml(files);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var dir = MustCast.mustCast(DirHtml.class, self);
            return EResult.ok(
                    new Artifact.Inline(makeBody.apply(ArtifactDirHtmlCodec.toValue(toArtifactDirHtml(dir)))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactDirHtml body;
            try {
                body = ArtifactDirHtmlCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("DirHtml data: failed to parse ArtifactDirHtml: " + e.getMessage());
            }
            return EResult.ok(fromArtifactDirHtml(body));
        }
    };
}
