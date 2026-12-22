package compilerxyz.main.eval;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactBodyExporter;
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
    private final TMap<QExprId, TraceEntry.Variant.Bind> bindLast = new TMap<>();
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
        var last = bindLast.getOpt(loc);
        same:
        if (last.optIsSome()) {
            var a = last.optUnwrap();
            if (!a.keyLiteral().equals(bind.keyLiteral())
                    || !a.identity().equals(bind.identity())
                    || !a.stateId().equals(bind.stateId())
                    || !a.valueIdentity().equals(bind.valueIdentity())
                    || !a.display().equals(bind.display())
                    || !a.path().equals(bind.path())
                    || a.supplements().size() != bind.supplements().size()
                    || !artifactSame(a.metadata(), bind.metadata())) break same;
            for (int i = 0; i < a.supplements().size(); i++) {
                var sa = a.supplements().get(i);
                var sb = bind.supplements().get(i);
                if (!sa.supplementer().equals(sb.supplementer())) break same;
                if (!artifactSame(Opt.some(sa.artifact()), Opt.some(sb.artifact()))) break same;
            }
            return;
        }
        bindLast.put(loc, bind);
        entries.add(new TraceEntry(ArtifactExpr.ArtifactQExprId.fromQExprId(loc), bind));
    }

    private static boolean artifactSame(Opt<Artifact> a, Opt<Artifact> b) {
        return switch (a) {
            case Opt.None<Artifact> optA -> b.optIsNone();
            case Opt.Some<Artifact> optA ->
                switch (b) {
                    case Opt.None<Artifact> optB -> false;
                    case Opt.Some<Artifact> optB ->
                        switch (optA.value()) {
                            case Artifact.Ref artifactA ->
                                switch (optB.value()) {
                                    case Artifact.Ref artifactB ->
                                        artifactA.id().equals(artifactB.id());
                                    case Artifact.Inline artifactB -> false;
                                };
                            case Artifact.Inline artifactA ->
                                switch (optB.value()) {
                                    case Artifact.Ref artifactB -> false;
                                    case Artifact.Inline artifactB -> bodySame(artifactA.body(), artifactB.body());
                                };
                        };
                };
        };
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

    private static boolean bodySame(ArtifactBody a, ArtifactBody b) {
        if (!JsonValues.equal(a.data(), b.data())) return false;
        return switch (a.exporter()) {
            case ArtifactBodyExporter.Root exporterA ->
                switch (b.exporter()) {
                    case ArtifactBodyExporter.Root exporterB -> true;
                    case ArtifactBodyExporter.Body exporterB -> false;
                    case ArtifactBodyExporter.SourceRef exporterB -> false;
                };
            case ArtifactBodyExporter.SourceRef exporterA ->
                switch (b.exporter()) {
                    case ArtifactBodyExporter.Root exporterB -> false;
                    case ArtifactBodyExporter.Body exporterB -> false;
                    case ArtifactBodyExporter.SourceRef exporterB ->
                        exporterA.id().equals(exporterB.id());
                };
            case ArtifactBodyExporter.Body exporterA ->
                switch (b.exporter()) {
                    case ArtifactBodyExporter.Root exporterB -> false;
                    case ArtifactBodyExporter.Body exporterB -> bodySame(exporterA.inner(), exporterB.inner());
                    case ArtifactBodyExporter.SourceRef exporterB -> false;
                };
        };
    }
}
