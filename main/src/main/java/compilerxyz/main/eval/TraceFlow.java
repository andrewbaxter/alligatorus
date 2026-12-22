package compilerxyz.main.eval;

import compilerxyz.prelude.util.Opt;

public sealed interface TraceFlow {
    record Exit(ArtifactExpr.ArtifactQExprId target) implements TraceFlow {}

    record Throws(Opt<ArtifactExpr.ArtifactQExprId> handler) implements TraceFlow {}
}
