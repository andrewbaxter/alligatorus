package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;

@BuiltinFull(uniqueId = 6611L, lift = false)
public final class CompileTrace {
    private final TList<TraceEntry> entries = new TList<>();
    private final TSet<TraceEntry> seen = new TSet<>();
    private final TMap<QExprId, TraceEntry.Variant.Bind> bindLast = new TMap<>();

    synchronized void bind(
            QExprId loc,
            Opt<Unique> typeId,
            String display,
            Opt<Artifact> metadata,
            TList<TraceEntry.Supplement> supplements) {
        var bind = new TraceEntry.Variant.Bind(typeId, display, metadata, supplements);
        var last = bindLast.getOpt(loc);
        if (last.optIsSome() && last.optUnwrap().equals(bind)) return;
        bindLast.put(loc, bind);
        entries.add(new TraceEntry(ArtifactExpr.ArtifactQExprId.fromQExprId(loc), bind));
    }

    synchronized void scopeUse(QExprId loc, QExprId bind) {
        once(new TraceEntry(
                ArtifactExpr.ArtifactQExprId.fromQExprId(loc),
                new TraceEntry.Variant.ScopeUse(ArtifactExpr.ArtifactQExprId.fromQExprId(bind))));
    }

    public synchronized void fieldDef(QExprId loc, Unique typeId, ConstKey key, Opt<QExprId> keyLiteral) {
        once(new TraceEntry(
                ArtifactExpr.ArtifactQExprId.fromQExprId(loc),
                new TraceEntry.Variant.FieldDef(
                        typeId, key, keyLiteral.optMap(ArtifactExpr.ArtifactQExprId::fromQExprId))));
    }

    synchronized void fieldUse(
            QExprId loc, Opt<Unique> typeId, ConstKey key, Opt<QExprId> definition, Opt<QExprId> keyLiteral) {
        once(new TraceEntry(
                ArtifactExpr.ArtifactQExprId.fromQExprId(loc),
                new TraceEntry.Variant.FieldUse(
                        typeId,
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
