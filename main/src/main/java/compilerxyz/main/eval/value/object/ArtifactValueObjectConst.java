package compilerxyz.main.eval.value.object;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;

public record ArtifactValueObjectConst(Artifact type, Artifact data, Opt<ArtifactExpr.ArtifactQExprId> origin)
        implements SafeJsonSerializable {}
