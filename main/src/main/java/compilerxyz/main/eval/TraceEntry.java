package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.safejson.SafeJsonSerializable;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;

public record TraceEntry(ArtifactExpr.ArtifactQExprId loc, Variant variant) implements SafeJsonSerializable {
    public record Supplement(String supplementer, Artifact artifact) {}

    public sealed interface Variant {
        record Bind(
                Opt<ArtifactExpr.ArtifactQExprId> keyLiteral,
                Opt<Unique> identity,
                Opt<Unique> stateId,
                Opt<Unique> valueIdentity,
                String display,
                Opt<String> path,
                Opt<Artifact> metadata,
                TList<Supplement> supplements)
                implements Variant {}

        record ScopeUse(ArtifactExpr.ArtifactQExprId bind, Opt<ArtifactExpr.ArtifactQExprId> keyLiteral)
                implements Variant {}

        record Flow(TraceFlow flow) implements Variant {}

        record Call(
                Opt<Unique> calleeIdentity,
                Artifact callee,
                Opt<ArtifactExpr.ArtifactQExprId> self,
                ArtifactExpr.ArtifactQExprId arg)
                implements Variant {}

        record FieldDef(Unique identity, ConstKey key, Opt<ArtifactExpr.ArtifactQExprId> keyLiteral)
                implements Variant {}

        record FieldUse(
                Opt<Unique> identity,
                ConstKey key,
                Opt<ArtifactExpr.ArtifactQExprId> definition,
                Opt<ArtifactExpr.ArtifactQExprId> keyLiteral)
                implements Variant {}
    }
}
