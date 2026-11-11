package compilerxyz.main.eval.builtin;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ExporterRootDelegate;
import compilerxyz.main.eval.EResult;
import compilerxyz.main.eval.ExprContext;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.gen.codec.ArtifactDirHandleCodec;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.nio.file.Path;
import java.util.function.Function;

@BuiltinFull(uniqueId = 6469L, exporter = "DIR_HANDLE")
public final class DirHandle {
    private final TOrderedMap<String, byte[]> files;
    private final TList<String> directories;

    DirHandle(TOrderedMap<String, byte[]> files, TList<String> directories) {
        this.files = files;
        this.directories = directories;
    }

    private static String key(String path, String what) {
        var relative = Path.of(path);
        if (relative.isAbsolute()) throw new DynPanic(what + ": path must be relative: " + path);
        var normal = relative.normalize();
        if (normal.toString().isEmpty() || normal.startsWith("..")) {
            throw new DynPanic(what + ": path escapes the sandbox directory: " + path);
        }
        return normal.toString();
    }

    private boolean directory(String key) {
        for (var known : directories) {
            if (known.equals(key)) return true;
        }
        return false;
    }

    public FileHandle open(String path) {
        var found = files.getOpt(key(path, "dir.open"));
        if (found.optIsNone()) throw new DynPanic("dir.open: file not found: " + path);
        return new FileHandle(found.optUnwrap());
    }

    public boolean exists(String path) {
        var key = key(path, "dir.exists");
        return files.getOpt(key).optIsSome() || directory(key);
    }

    public TList<String> list(String path) {
        var parent = path.isEmpty() ? "" : key(path, "dir.list");
        if (!parent.isEmpty() && !directory(parent)) throw new DynPanic("dir.list: directory not found: " + path);
        var names = new TList<String>();
        var prefix = parent.isEmpty() ? parent : parent + "/";
        for (var candidates : TList.of(TList.from(files.keySet()), directories)) {
            for (var candidate : candidates) {
                if (candidate.startsWith(prefix) && candidate.indexOf('/', prefix.length()) < 0) {
                    names.add(candidate.substring(prefix.length()));
                }
            }
        }
        names.sort(String::compareTo);
        return names;
    }

    public static final ExporterRootDelegate DELEGATE = new ExporterRootDelegate() {
        @Override
        public EResult<Artifact> exporterRootDelegateSelfExport(
                ExprContext xx, QExprId loc, Object self, Function<JsonValue, ArtifactBody> makeBody) {
            var handle = MustCast.mustCast(DirHandle.class, self);
            var body = new ArtifactDirHandle(Dir.toArtifactDir(new Dir(handle.files)), handle.directories);
            return EResult.ok(new Artifact.Inline(makeBody.apply(ArtifactDirHandleCodec.toValue(body))));
        }

        @Override
        public EResult<Object> exporterRootDelegateSelfFromArtifactData(
                ExprContext xx, QExprId loc, Opt<ArtifactIdSource> id, JsonValue data) {
            ArtifactDirHandle body;
            try {
                body = ArtifactDirHandleCodec.fromValue(data);
            } catch (Json.DeserializationException e) {
                throw new CacheDamaged("DirHandle data: failed to parse ArtifactDirHandle: " + e.getMessage());
            }
            return EResult.ok(new DirHandle(Dir.fromArtifactDir(body.files()).files(), body.directories()));
        }
    };
}
