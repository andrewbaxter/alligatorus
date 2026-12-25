package compilerxyz.main.eval;

import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactImportScope;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.aspect.AspectLiftScope;
import compilerxyz.main.eval.builtin.ExecNix;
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
    final Counter evalRootCounter = new Counter();
    private final TMap<QExprId, Counter> creations = new TMap<>();
    public final Artifacts artifacts;
    public final ArtifactImportScope artifactImportScope = new ArtifactImportScope();
    public final AspectLiftScope aspectLiftScope = new AspectLiftScope();
    public final ExecSandboxes execSandboxes;
    public final ExecNix execNix;
    final GlobalContext gx;
    public final CompileConfigId compileConfig;
    public final CompileTrace trace = new CompileTrace();
    final TSet<DefSetId> installedDefSets = new TSet<>();
    public Opt<DefinitionSet> definitionSetOpen = Opt.none();

    public final SourceId sourceId;
    public final SourceSpecAbsolute currentSpec;
    final TList<CompileId> dependencies = new TList<>();
    final TList<CompileId> localDependencies = new TList<>();
    final TList<Compiles.LocalMeta> localData = new TList<>();
    final TList<RemoteOrigin> fetches = new TList<>();
    final TMap<BindSite, BindUse> binds = new TMap<>();
    private final TSet<StatementSite> statements = new TSet<>();
    private final TSet<StatementSite> functions = new TSet<>();
    private final TSet<StatementSite> bodies = new TSet<>();
    private final TSet<StatementSite> interfaceMethods = new TSet<>();
    private final TSet<StatementSite> rootCalls = new TSet<>();
    private final TSet<CallEdge> calls = new TSet<>();
    private final TSet<CallReference> references = new TSet<>();

    public final CompileImportContextDynamic dynamic;

    CompileImportContext(
            GlobalContext gx,
            CompileConfigId compileConfig,
            SourceId sourceId,
            TList<CompileId> compilePath,
            SourceSpecAbsolute currentSpec) {
        this.gx = gx;
        this.artifacts = gx.artifacts;
        this.execSandboxes = gx.execSandboxes;
        this.execNix = gx.execNix;
        this.compileConfig = compileConfig;
        this.sourceId = sourceId;
        this.compilePath = compilePath;
        this.currentSpec = currentSpec;
        this.dynamic = new CompileImportContextDynamic(gx);
    }

    public CompileId compileId() {
        return new CompileId(compileConfig, sourceId);
    }

    public QExprId rootLoc() {
        return QExprId.root(sourceId, Opt.none());
    }

    public synchronized CreationId creationNext(QExprId loc) {
        return new CreationId(
                compileId(),
                loc,
                creations.computeIfAbsentT(loc, k -> new Counter()).next());
    }

    public DefSetId defSetIdNext(QExprId loc) {
        return new DefSetId(creationNext(loc));
    }

    private long artifactIds = 0;

    public synchronized ArtifactIdSource artifactIdNext() {
        var id = new ArtifactIdSource(compileId(), artifactIds);
        artifactIds++;
        return id;
    }

    private long scopeIds = 0;

    public long scopeIdNext() {
        scopeIds++;
        return scopeIds;
    }

    public Unique uniqueNext(QExprId loc) {
        return new Unique.Source(creationNext(loc));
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
        statements.add(new StatementSite(
                statement.loc().source(), statement.loc().expr().optUnwrap()));
    }

    synchronized void bodyNote(BodyDeclaration declaration) {
        switch (declaration) {
            case BodyDeclaration.Direct body -> {
                functions.add(body.declaration());
                bodies.add(body.body());
                calls.add(new CallEdge(body.declaration(), body.body()));
            }
            case BodyDeclaration.Impl body -> {
                bodies.add(body.body());
                callNote(body.interfaceMethod(), body.body());
            }
        }
    }

    synchronized void interfaceMethodNote(StatementSite method) {
        interfaceMethods.add(method);
    }

    synchronized void referenceNote(CallReference reference) {
        references.add(reference);
    }

    private void callNote(Opt<StatementSite> from, StatementSite to) {
        switch (from) {
            case Opt.Some<StatementSite> opt -> calls.add(new CallEdge(opt.value(), to));
            case Opt.None<StatementSite> opt -> rootCalls.add(to);
        }
    }

    synchronized SiteRecords siteRecords(TList<ExprErr> errors) {
        for (var reference : references) {
            var target = reference.target().callTargetSite();
            if (target.optIsSome()) callNote(reference.from(), target.optUnwrap());
        }
        var interrupted = new TSet<StatementSite>();
        for (var error : errors) {
            var at = Opt.some(error.loc());
            while (at.optIsSome()) {
                var loc = at.optUnwrap();
                if (loc.expr().optIsSome()) interrupted.add(CallRecords.siteOf(loc));
                at = loc.site();
            }
        }
        return new SiteRecords(statements, functions, bodies, interfaceMethods, rootCalls, calls, interrupted);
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
