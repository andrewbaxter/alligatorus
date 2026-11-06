package compilerxyz.main.eval;

import compilerxyz.main.artifact.ArtifactImportScope;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.eval.builtin.FileHandle;
import compilerxyz.main.eval.dynamic.CompileImportContextDynamic;
import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.main.gen.Binding;
import compilerxyz.main.langhelp.Compiles;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;

@BuiltinFull(uniqueId = 6534L)
public final class CompileImportContext {
    Opt<Binding> builtinScopeRootBinding = Opt.none();

    final TList<CompileId> compilePath;
    private final Counter defSetCounter = new Counter();
    final Counter evalRootCounter = new Counter();
    private final Counter uniqueCounter = new Counter();
    public final Artifacts artifacts;
    public final ArtifactImportScope artifactImportScope = new ArtifactImportScope();
    final GlobalContext gx;
    public final ImportStateId importState;
    final TSet<DefSetId> installedDefSets = new TSet<>();

    public final SourceId sourceId;
    public final SourceSpecAbsolute currentSpec;
    final TList<CompileId> dependencies = new TList<>();
    final TList<CompileId> localDependencies = new TList<>();
    final TList<Compiles.LocalMeta> localData = new TList<>();
    private final TMap<String, ImportRequest> fileImportRequests = new TMap<>();

    public final CompileImportContextDynamic dynamic;

    CompileImportContext(
            GlobalContext gx,
            ImportStateId importState,
            SourceId sourceId,
            TList<CompileId> compilePath,
            SourceSpecAbsolute currentSpec) {
        this.gx = gx;
        this.artifacts = gx.artifacts;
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

    public Unique uniqueNext() {
        return new Unique.Source(compileId(), uniqueCounter.next());
    }

    synchronized void fileImportRequestPut(String specKey, ImportRequest request) {
        fileImportRequests.put(specKey, request);
    }

    synchronized void dependencyAdd(CompileId id) {
        dependencies.add(id);
    }

    synchronized void localDependencyAdd(CompileId id) {
        localDependencies.add(id);
    }

    synchronized void localDataAdd(Compiles.LocalMeta meta) {
        localData.add(meta);
    }

    synchronized boolean local() {
        var own =
                switch (currentSpec) {
                    case SourceSpecAbsolute.Local l -> true;
                    case SourceSpecAbsolute.Remote r -> false;
                    case SourceSpecAbsolute.Virtual v -> false;
                };
        return own || !localDependencies.isEmpty() || !localData.isEmpty();
    }

    public FileHandle importFile(String specKey) {
        ImportRequest request;
        synchronized (this) {
            var found = fileImportRequests.getOpt(specKey);
            if (found.optIsNone()) {
                throw new IllegalStateException("import_file: no resolved request for " + specKey);
            }
            request = found.optUnwrap();
        }
        Sources.SourceData data;
        switch (gx.sources.sourcesGetData(request)) {
            case Result.Ok<Sources.SourceData, String> ok -> data = ok.value();
            case Result.Err<Sources.SourceData, String> err -> throw new DynPanic("import: " + err.error());
        }
        if (data.local().optIsSome()) localDataAdd(data.local().optUnwrap());
        return new FileHandle(data.bytes());
    }
}
