package compilerxyz.main.artifact;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.annotations.BuiltinPath;
import compilerxyz.prelude.util.Opt;

@BuiltinFull(uniqueId = 6536L)
@BuiltinPath("eval.artifacts")
public interface Artifacts {
    Opt<ArtifactBody> artifactsGet(ArtifactIdSource id);

    void artifactsSet(ArtifactIdSource id, ArtifactBody body);
}
