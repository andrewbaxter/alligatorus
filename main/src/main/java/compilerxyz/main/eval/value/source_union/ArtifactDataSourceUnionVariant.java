package compilerxyz.main.eval.value.source_union;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.eval.ArtifactExpr;
import compilerxyz.main.eval.ConstKey;
import compilerxyz.prelude.util.Opt;

public record ArtifactDataSourceUnionVariant(
        ConstKey tag, Artifact type, Opt<ArtifactExpr.ArtifactQExprId> keyLiteral) {}
