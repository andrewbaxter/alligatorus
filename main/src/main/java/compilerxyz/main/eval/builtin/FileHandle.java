package compilerxyz.main.eval.builtin;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.gen.codec.ArtifactFileHandleCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import java.util.Arrays;
import java.util.function.Function;

@BuiltinFull(uniqueId = 6467L, exporter = "FILE_HANDLE")
public final class FileHandle {
    public final int len;
    private final byte[] bytes;

    public FileHandle(byte[] bytes) {
        this.bytes = bytes;
        this.len = bytes.length;
    }

    public byte[] read(int offset, int len) {
        if (offset < 0 || len < 0 || offset + len > this.bytes.length) {
            throw new DynPanic("file.read: range [" + offset + ", " + (offset + len) + ") outside file of length "
                    + this.bytes.length);
        }
        return Arrays.copyOfRange(this.bytes, offset, offset + len);
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var handle = MustCast.mustCast(FileHandle.class, self);
            return EResult.ok(new Artifact.Inline(
                    makeBody.apply(ArtifactFileHandleCodec.toValue(new ArtifactFileHandle(handle.bytes)))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactFileHandle body;
            try {
                body = ArtifactFileHandleCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("FileHandle data: failed to parse ArtifactFileHandle: " + e.getMessage());
            }
            return EResult.ok(new FileHandle(body.bytes()));
        }
    };
}
