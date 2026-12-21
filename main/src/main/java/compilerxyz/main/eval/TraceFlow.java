package compilerxyz.main.eval;

import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public sealed interface TraceFlow {
    record Branch(ArtifactExpr.ArtifactQExprId condition, ArtifactExpr.ArtifactQExprId body) {}

    record Seq(TList<ArtifactExpr.ArtifactQExprId> steps) implements TraceFlow {}

    record Branches(
            Opt<ArtifactExpr.ArtifactQExprId> base, TList<Branch> branches, Opt<ArtifactExpr.ArtifactQExprId> fallback)
            implements TraceFlow {}

    record Loop(ArtifactExpr.ArtifactQExprId body) implements TraceFlow {}

    record Labeled(Opt<String> label, ArtifactExpr.ArtifactQExprId inner) implements TraceFlow {}

    record Exit(ArtifactExpr.ArtifactQExprId target) implements TraceFlow {}

    record Try(
            ArtifactExpr.ArtifactQExprId body,
            Opt<ArtifactExpr.ArtifactQExprId> handler,
            Opt<ArtifactExpr.ArtifactQExprId> finallyBlock)
            implements TraceFlow {}

    record Throws(Opt<ArtifactExpr.ArtifactQExprId> handler) implements TraceFlow {}
}
