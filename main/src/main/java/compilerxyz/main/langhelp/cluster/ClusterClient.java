package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.artifact.ArtifactBody;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.artifact.Artifacts;
import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.EventLog;
import compilerxyz.main.cluster.FileRead;
import compilerxyz.main.cluster.FileReadFailed;
import compilerxyz.main.cluster.FileReadFailedData;
import compilerxyz.main.cluster.FileReadOk;
import compilerxyz.main.cluster.FileReadOkData;
import compilerxyz.main.cluster.FileStat;
import compilerxyz.main.cluster.FileStatAbsent;
import compilerxyz.main.cluster.FileStatDirectory;
import compilerxyz.main.cluster.FileStatDirectoryData;
import compilerxyz.main.cluster.FileStatFailed;
import compilerxyz.main.cluster.FileStatFailedData;
import compilerxyz.main.cluster.FileStatFile;
import compilerxyz.main.cluster.FileStatFileData;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestArtifactGet;
import compilerxyz.main.cluster.RequestArtifactGetData;
import compilerxyz.main.cluster.RequestBuild;
import compilerxyz.main.cluster.RequestBuildData;
import compilerxyz.main.cluster.RequestFileRead;
import compilerxyz.main.cluster.RequestFileStat;
import compilerxyz.main.cluster.RequestUniverseBegin;
import compilerxyz.main.cluster.RequestUniverseBeginData;
import compilerxyz.main.cluster.RequestUniverseComplete;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseArtifactGet;
import compilerxyz.main.cluster.ResponseBuilt;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseFailedData;
import compilerxyz.main.cluster.ResponseFileRead;
import compilerxyz.main.cluster.ResponseFileStats;
import compilerxyz.main.cluster.ResponseFileStatsData;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.cluster.ResponseUniverseBegun;
import compilerxyz.main.cluster.RoleClient;
import compilerxyz.main.cluster.UniverseRunData;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileRes;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.LocalFiles;
import compilerxyz.main.langhelp.cache.CompileProductCodec;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Optional;
import java.util.function.Consumer;

public final class ClusterClient implements Artifacts, AutoCloseable {
    public record Built(
            CompileId root, Opt<CompileRes> res, TList<ExprErr> errors, TMap<SourceId, SourceSpecAbsolute> sources) {}

    private final ClusterConn conn;
    private final CompileProductCodec codec = new CompileProductCodec();

    private ClusterClient(ClusterConn conn) {
        this.conn = conn;
    }

    public static Result<ClusterClient, String> connect(
            ClusterKeys keys,
            String host,
            int port,
            String controlFingerprint,
            String name,
            LocalFiles files,
            Consumer<String> log) {
        var accepted = new TSet<String>();
        accepted.add(controlFingerprint);
        var handler = new ClusterHandler() {
            @Override
            public Response clusterHandlerRequest(Request request) {
                return switch (request) {
                    case RequestFileStat requestVariant -> {
                        var paths = new TList<String>();
                        for (var path : requestVariant.value().paths()) paths.add(path);
                        var stats = new ArrayList<FileStat>(paths.size());
                        for (var stat : files.localFilesStatAll(paths)) {
                            stats.add(
                                    switch (stat) {
                                        case Result.Err<LocalFiles.LocalFileStat, String> result ->
                                            new FileStatFailed(new FileStatFailedData(result.error()));
                                        case Result.Ok<LocalFiles.LocalFileStat, String> result ->
                                            switch (result.value()) {
                                                case LocalFiles.LocalFileStat.Absent localFileStat ->
                                                    new FileStatAbsent();
                                                case LocalFiles.LocalFileStat.Directory localFileStat ->
                                                    new FileStatDirectory(
                                                            new FileStatDirectoryData(localFileStat.mtimeMs()));
                                                case LocalFiles.LocalFileStat.File localFileStat ->
                                                    new FileStatFile(new FileStatFileData(localFileStat.mtimeMs()));
                                            };
                                    });
                        }
                        yield new ResponseFileStats(new ResponseFileStatsData(stats));
                    }
                    case RequestFileRead requestVariant -> {
                        FileRead read = switch (files.localFilesRead(
                                requestVariant.value().path())) {
                            case Result.Err<LocalFiles.LocalFileRead, String> result ->
                                new FileReadFailed(new FileReadFailedData(result.error()));
                            case Result.Ok<LocalFiles.LocalFileRead, String> result ->
                                new FileReadOk(new FileReadOkData(
                                        Base64.getEncoder()
                                                .encodeToString(result.value().bytes()),
                                        result.value().mtimeMs()));
                        };
                        yield new ResponseFileRead(read);
                    }
                    default -> new ResponseFailed(new ResponseFailedData("not a request a client answers"));
                };
            }

            @Override
            public void clusterHandlerEvent(Event event) {
                switch (event) {
                    case EventLog eventVariant ->
                        log.accept(eventVariant.value().message());
                    default -> {}
                }
            }

            @Override
            public void clusterHandlerClosed() {}
        };
        return switch (ClusterConn.dial(new ClusterTls(keys, accepted), host, port, new RoleClient(), name, handler)) {
            case Result.Ok<ClusterConn, String> result -> Result.ok(new ClusterClient(result.value()));
            case Result.Err<ClusterConn, String> result -> Result.err(result.error());
        };
    }

    @Override
    public Opt<ArtifactBody> artifactsGet(ArtifactIdSource id) {
        var response = conn.connRequest(new RequestArtifactGet(
                new RequestArtifactGetData(ClusterCodec.compileIdOut(id.compileId()), id.index())));
        return switch (response) {
            case ResponseArtifactGet responseVariant ->
                responseVariant.value().body().isPresent()
                        ? Opt.some(ArtifactJson.decodeArtifactBody(ClusterJson.fromNode(
                                responseVariant.value().body().get())))
                        : Opt.none();
            default -> throw new IllegalStateException("unexpected answer to artifact_get: " + response);
        };
    }

    @Override
    public void artifactsSet(ArtifactIdSource id, ArtifactBody body) {
        throw new IllegalStateException("a cluster client only reads artifacts");
    }

    public Result<UniverseRunData, String> clientUniverseBegin(String universe) {
        Response response;
        try {
            response = conn.connRequest(new RequestUniverseBegin(new RequestUniverseBeginData(universe)));
        } catch (ClusterDisconnected e) {
            return Result.err("the control node connection ended: " + e.getMessage());
        }
        return switch (response) {
            case ResponseUniverseBegun responseVariant -> Result.ok(responseVariant.value());
            case ResponseFailed responseVariant ->
                Result.err(responseVariant.value().message());
            default -> Result.err("unexpected answer to universe_begin: " + response);
        };
    }

    public Opt<String> clientUniverseComplete(UniverseRunData run) {
        Response response;
        try {
            response = conn.connRequest(new RequestUniverseComplete(run));
        } catch (ClusterDisconnected e) {
            return Opt.some("the control node connection ended: " + e.getMessage());
        }
        return switch (response) {
            case ResponseOk responseVariant -> Opt.none();
            case ResponseFailed responseVariant ->
                Opt.some(responseVariant.value().message());
            default -> Opt.some("unexpected answer to universe_complete: " + response);
        };
    }

    public Response clientRequest(Request request) {
        return conn.connRequest(request);
    }

    public Result<Built, String> clientBuildKept(String path, ImportCredentials credentials) {
        return build(path, Opt.none(), credentials, true);
    }

    public Result<Built, String> clientBuild(
            String path, Opt<UniverseRunData> universe, ImportCredentials credentials) {
        return build(path, universe, credentials, false);
    }

    private Result<Built, String> build(
            String path, Opt<UniverseRunData> universe, ImportCredentials credentials, boolean keep) {
        Response response;
        try {
            response = conn.connRequest(new RequestBuild(new RequestBuildData(
                    ClusterCodec.credentialsOut(credentials),
                    keep,
                    path,
                    universe.optIsSome() ? Optional.of(universe.optUnwrap()) : Optional.empty())));
        } catch (ClusterDisconnected e) {
            return Result.err("the control node connection ended: " + e.getMessage());
        }
        return switch (response) {
            case ResponseBuilt responseVariant -> {
                var data = responseVariant.value();
                var errorValues = new TList<JsonValue>();
                for (var node : data.errors()) errorValues.add(ClusterJson.fromNode(node));
                var sources = new TMap<SourceId, SourceSpecAbsolute>();
                for (var name : data.sources()) {
                    sources.put(new SourceId(name.id()), SourceSpecAbsolute.sourceSpecAbsoluteParseKey(name.specKey()));
                }
                yield Result.ok(new Built(
                        ClusterCodec.compileIdIn(data.root()),
                        data.res().isPresent()
                                ? Opt.some(codec.compileProductCodecResFromValue(
                                        ClusterJson.fromNode(data.res().get())))
                                : Opt.none(),
                        codec.compileProductCodecErrorsFromValue(new JsonValueArray(errorValues)),
                        sources));
            }
            case ResponseFailed responseVariant ->
                Result.err(responseVariant.value().message());
            default -> Result.err("unexpected answer to build: " + response);
        };
    }

    @Override
    public void close() {
        conn.close();
    }
}
