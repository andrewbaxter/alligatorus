package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record ArtifactTypeMetadata(String display, TList<Field> fields) implements SafeJsonSerializable {
    public record Field(
            ConstKey key, String display, Opt<Artifact> metadata, Opt<ArtifactExpr.ArtifactQExprId> definition) {}
}
