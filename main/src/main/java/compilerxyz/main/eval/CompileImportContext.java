package compilerxyz.main.eval;

import compilerxyz.main.artifact.ArtifactImportScope;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.aspect.AspectLiftScope;
import compilerxyz.main.eval.builtin.ExecSandboxes;
import compilerxyz.main.eval.dynamic.CompileImportContextDynamic;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.syntax.RemoteOrigin;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;

@BuiltinFull(uniqueId = 6534L)
public final class CompileImportContext {
    Opt<Binding> builtinScopeRootBinding = Opt.none();
    Opt<TOrderedMap<ConstKey, Binding>> builtinScopeEntries = Opt.none();

    final TList<CompileId> compilePath;
    private final Counter defSetCounter = new Counter();
    final Counter evalRootCounter = new Counter();
    private final Counter uniqueCounter = new Counter();
    public final Artifacts artifacts;
    public final ArtifactImportScope artifactImportScope = new ArtifactImportScope();
    public final AspectLiftScope aspectLiftScope = new AspectLiftScope();
    public final ExecSandboxes execSandboxes;
    final GlobalContext gx;
    public final ImportStateId importState;
    final TSet<DefSetId> installedDefSets = new TSet<>();
    public Opt<DefinitionSet> definitionSetOpen = Opt.none();

    public final SourceId sourceId;
    public final SourceSpecAbsolute currentSpec;
    final TList<CompileId> dependencies = new TList<>();
    final TList<CompileId> localDependencies = new TList<>();
    final TList<Compiles.LocalMeta> localData = new TList<>();
    final TList<RemoteOrigin> fetches = new TList<>();
    final TMap<BindSite, BindUse> binds = new TMap<>();
    final SiteRecords sites = new SiteRecords(new TSet<>(), new TSet<>(), new TSet<>());

    public final CompileImportContextDynamic dynamic;

    CompileImportContext(
            GlobalContext gx,
            ImportStateId importState,
            SourceId sourceId,
            TList<CompileId> compilePath,
            SourceSpecAbsolute currentSpec) {
        this.gx = gx;
        this.artifacts = gx.artifacts;
        this.execSandboxes = gx.execSandboxes;
        this.importState = importState;
        this.sourceId = sourceId;
        this.compilePath = compilePath;
        this.currentSpec = currentSpec;
        this.dynamic = new CompileImportContextDynamic(gx);
    }

    public CompileId compileId() {
        return new CompileId(importState, sourceId);
    }

    public DefSetId defSetIdNext() {
        return new DefSetId(compileId(), defSetCounter.next());
    }

    private long scopeIds = 0;

    public long scopeIdNext() {
        scopeIds++;
        return scopeIds;
    }

    public Unique uniqueNext() {
        return new Unique.Source(compileId(), uniqueCounter.next());
    }

    synchronized void dependencyAdd(CompileId id) {
        dependencies.add(id);
    }

    synchronized void localDependencyAdd(CompileId id) {
        localDependencies.add(id);
    }

    synchronized void bindNote(BindSite site, BindUse use) {
        binds.put(site, binds.getOpt(site).optUnwrapOr(BindUse.NONE).bindUseMerge(use));
    }

    synchronized void statementNote(Expr statement) {
        sites.statements()
                .add(new StatementSite(
                        statement.loc().source(), statement.loc().expr().optUnwrap()));
    }

    synchronized void bodyNote(Expr body) {
        sites.bodies()
                .add(new StatementSite(body.loc().source(), body.loc().expr().optUnwrap()));
    }

    synchronized void callNote(StatementSite body) {
        sites.calls().add(body);
    }

    synchronized void fetchNote(SourceSpecAbsolute spec) {
        switch (spec) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> {}
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> fetches.add(sourceSpecAbsolute.origin());
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> {}
        }
    }

    synchronized void localDataAdd(Compiles.LocalMeta meta) {
        localData.add(meta);
    }

    synchronized boolean local() {
        var own = switch (currentSpec) {
            case SourceSpecAbsolute.Local sourceSpecAbsolute -> true;
            case SourceSpecAbsolute.Remote sourceSpecAbsolute -> false;
            case SourceSpecAbsolute.Virtual sourceSpecAbsolute -> false;
        };
        return own || !localDependencies.isEmpty() || !localData.isEmpty();
    }
}
