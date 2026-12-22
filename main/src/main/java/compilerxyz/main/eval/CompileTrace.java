package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.gen.codec.TraceEntryVariantBindCodec;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;

@BuiltinFull(uniqueId = 6611L, lift = false)
public final class CompileTrace {
    private final TList<TraceEntry> entries = new TList<>();
    private final TSet<TraceEntry> seen = new TSet<>();
    private final TMap<QExprId, String> bindLast = new TMap<>();
    private final TSet<QExprId> calls = new TSet<>();

    synchronized void bind(
            QExprId loc,
            Opt<QExprId> keyLiteral,
            Opt<Unique> identity,
            Opt<Unique> stateId,
            Opt<Unique> valueIdentity,
            String display,
            Opt<String> path,
            Opt<Artifact> metadata,
            TList<TraceEntry.Supplement> supplements) {
        var bind = new TraceEntry.Variant.Bind(
                keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId),
                identity,
                stateId,
                valueIdentity,
                display,
                path,
                metadata,
                supplements);
        var serialized = JsonValues.serialize(TraceEntryVariantBindCodec.toValue(bind));
        var last = bindLast.getOpt(loc);
        if (last.optIsSome() && last.optUnwrap().equals(serialized)) return;
        bindLast.put(loc, serialized);
        entries.add(new TraceEntry(ArtifactExpr.ArtifactQExprId.fromQExprId(loc), bind));
    }

    synchronized void scopeUse(QExprId loc, QExprId bind, Opt<QExprId> keyLiteral) {
        once(new TraceEntry(
                ArtifactExpr.ArtifactQExprId.fromQExprId(loc),
                new TraceEntry.Variant.ScopeUse(
                        ArtifactExpr.ArtifactQExprId.fromQExprId(bind),
                        keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId))));
    }

    synchronized boolean callSeen(QExprId loc) {
        return calls.contains(loc);
    }

    synchronized void call(QExprId loc, Opt<Unique> calleeIdentity, Artifact callee, Opt<QExprId> self, QExprId arg) {
        calls.add(loc);
        once(new TraceEntry(
                ArtifactExpr.ArtifactQExprId.fromQExprId(loc),
                new TraceEntry.Variant.Call(
                        calleeIdentity,
                        callee,
                        self.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId),
                        ArtifactExpr.ArtifactQExprId.fromQExprId(arg))));
    }

    synchronized void flow(QExprId loc, TraceFlow flow) {
        once(new TraceEntry(ArtifactExpr.ArtifactQExprId.fromQExprId(loc), new TraceEntry.Variant.Flow(flow)));
    }

    static ArtifactExpr.ArtifactQExprId at(QExprId loc) {
        return ArtifactExpr.ArtifactQExprId.fromQExprId(loc);
    }

    public synchronized void fieldDef(QExprId loc, Unique identity, ConstKey key, Opt<QExprId> keyLiteral) {
        once(new TraceEntry(
                ArtifactExpr.ArtifactQExprId.fromQExprId(loc),
                new TraceEntry.Variant.FieldDef(
                        identity, key, keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId))));
    }

    synchronized void fieldUse(
            QExprId loc, Opt<Unique> identity, ConstKey key, Opt<QExprId> definition, Opt<QExprId> keyLiteral) {
        once(new TraceEntry(
                ArtifactExpr.ArtifactQExprId.fromQExprId(loc),
                new TraceEntry.Variant.FieldUse(
                        identity,
                        key,
                        definition.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId),
                        keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId))));
    }

    private void once(TraceEntry entry) {
        if (seen.add(entry)) entries.add(entry);
    }

    synchronized TList<TraceEntry> entries() {
        return TList.from(entries);
    }
}
