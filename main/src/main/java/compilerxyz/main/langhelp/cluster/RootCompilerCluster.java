package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.cluster.UniverseRunData;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.main.langhelp.CacheView;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.MainError;
import compilerxyz.main.langhelp.RootCompiler;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;

public final class RootCompilerCluster implements RootCompiler {
    private final ClusterClient client;
    private final ImportCredentials importCredentials;
    private final TMap<SourceId, SourceSpecAbsolute> names = new TMap<>();
    private Opt<UniverseRunData> universeRun = Opt.none();

    public RootCompilerCluster(ClusterClient client, ImportCredentials importCredentials) {
        this.client = client;
        this.importCredentials = importCredentials;
    }

    @Override
    public Result<Compile.CompileResult, TList<MainError>> rootCompilerCompile(String path) {
        return switch (client.clientBuild(path, universeRun, importCredentials)) {
            case Result.Err<ClusterClient.Built, String> result ->
                Result.err(TList.of(new MainError(Opt.none(), TList.of(result.error()))));
            case Result.Ok<ClusterClient.Built, String> result -> {
                var built = result.value();
                synchronized (names) {
                    for (var entry : built.sources().entrySet()) names.put(entry.getKey(), entry.getValue());
                }
                if (!built.errors().isEmpty()) yield Result.err(MainError.fromExprErrs(built.errors()));
                if (built.res().optIsNone()) {
                    yield Result.err(TList.of(new MainError(
                            Opt.none(), TList.of("the control node reported neither a result nor errors"))));
                }
                var res = built.res().optUnwrap();
                Opt<Artifact> artifact = switch (res.result()) {
                    case CompileResResult.Ok compileResResult -> compileResResult.artifact();
                    case CompileResResult.Err compileResResult ->
                        throw new IllegalStateException("root compile errors were not reported");
                };
                yield Result.ok(new Compile.CompileResult(
                        res.logs(),
                        new TOrderedMap<String, byte[]>(),
                        new TOrderedMap<String, JavaClassCompiled>(),
                        artifact));
            }
        };
    }

    @Override
    public Artifacts rootCompilerArtifacts() {
        return client;
    }

    @Override
    public Opt<SourceSpecAbsolute> rootCompilerSourceName(SourceId id) {
        synchronized (names) {
            return names.getOpt(id);
        }
    }

    @Override
    public void rootCompilerUniverseBegin(String universe) {
        universeRun = switch (client.clientUniverseBegin(universe)) {
            case Result.Ok<UniverseRunData, String> result -> Opt.some(result.value());
            case Result.Err<UniverseRunData, String> result ->
                throw new IllegalStateException("cannot begin universe " + universe + ": " + result.error());
        };
    }

    @Override
    public void rootCompilerUniverseComplete() {
        if (universeRun.optIsSome()) {
            var failure = client.clientUniverseComplete(universeRun.optUnwrap());
            if (failure.optIsSome()) {
                throw new IllegalStateException(
                        "cannot complete universe " + universeRun.optUnwrap().universe() + ": " + failure.optUnwrap());
            }
        }
        universeRun = Opt.none();
    }

    @Override
    public CacheView rootCompilerView() {
        return new CacheViewCluster(client, importCredentials);
    }

    @Override
    public void close() {
        client.close();
    }
}
