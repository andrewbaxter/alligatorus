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
                Opt<Unique> typeId,
                Opt<Unique> stateId,
                String display,
                Opt<Artifact> metadata,
                TList<Supplement> supplements)
                implements Variant {}

        record ScopeUse(ArtifactExpr.ArtifactQExprId bind, Opt<ArtifactExpr.ArtifactQExprId> keyLiteral)
                implements Variant {}

        record Flow(TraceFlow flow) implements Variant {}

        record FieldDef(Unique typeId, ConstKey key, Opt<ArtifactExpr.ArtifactQExprId> keyLiteral) implements Variant {}

        record FieldUse(
                Opt<Unique> typeId,
                ConstKey key,
                Opt<ArtifactExpr.ArtifactQExprId> definition,
                Opt<ArtifactExpr.ArtifactQExprId> keyLiteral)
                implements Variant {}
    }
}
