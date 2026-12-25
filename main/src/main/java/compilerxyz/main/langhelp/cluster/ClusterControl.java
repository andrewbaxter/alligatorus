package compilerxyz.main.langhelp.cluster;

import com.fasterxml.jackson.databind.JsonNode;
import compilerxyz.main.artifact.ArtifactIdSource;
import compilerxyz.main.artifact.ArtifactJson;
import compilerxyz.main.cluster.CompileIdData;
import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.EventJobLog;
import compilerxyz.main.cluster.EventLog;
import compilerxyz.main.cluster.EventLogData;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestArtifactGet;
import compilerxyz.main.cluster.RequestArtifactGetData;
import compilerxyz.main.cluster.RequestArtifactSet;
import compilerxyz.main.cluster.RequestBuild;
import compilerxyz.main.cluster.RequestBuildData;
import compilerxyz.main.cluster.RequestCapacity;
import compilerxyz.main.cluster.RequestCompileErrors;
import compilerxyz.main.cluster.RequestCompileGet;
import compilerxyz.main.cluster.RequestCompilePut;
import compilerxyz.main.cluster.RequestConfigIntern;
import compilerxyz.main.cluster.RequestDiskKey;
import compilerxyz.main.cluster.RequestImportHints;
import compilerxyz.main.cluster.RequestJobCancel;
import compilerxyz.main.cluster.RequestJobCancelData;
import compilerxyz.main.cluster.RequestJobDone;
import compilerxyz.main.cluster.RequestJobRun;
import compilerxyz.main.cluster.RequestJobRunData;
import compilerxyz.main.cluster.RequestSourceData;
import compilerxyz.main.cluster.RequestSourceGet;
import compilerxyz.main.cluster.RequestSourceLocalMeta;
import compilerxyz.main.cluster.RequestUniverseBegin;
import compilerxyz.main.cluster.RequestUniverseComplete;
import compilerxyz.main.cluster.RequestViewCollect;
import compilerxyz.main.cluster.RequestViewCompile;
import compilerxyz.main.cluster.RequestViewDependencies;
import compilerxyz.main.cluster.RequestViewInvalidate;
import compilerxyz.main.cluster.RequestViewPrepare;
import compilerxyz.main.cluster.RequestViewRootForget;
import compilerxyz.main.cluster.RequestViewSourceId;
import compilerxyz.main.cluster.RequestViewSourceSpec;
import compilerxyz.main.cluster.RequestViewSourceText;
import compilerxyz.main.cluster.RequestViewTrace;
import compilerxyz.main.cluster.RequestViewTraceUnits;
import compilerxyz.main.cluster.RequestViewUnitsOf;
import compilerxyz.main.cluster.RequestViewUniverseFacts;
import compilerxyz.main.cluster.RequestWorkerStatus;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseArtifactGet;
import compilerxyz.main.cluster.ResponseArtifactGetData;
import compilerxyz.main.cluster.ResponseBuilt;
import compilerxyz.main.cluster.ResponseBuiltData;
import compilerxyz.main.cluster.ResponseCollected;
import compilerxyz.main.cluster.ResponseCollectedData;
import compilerxyz.main.cluster.ResponseCompileErrors;
import compilerxyz.main.cluster.ResponseCompileErrorsData;
import compilerxyz.main.cluster.ResponseCompileGet;
import compilerxyz.main.cluster.ResponseCompileIds;
import compilerxyz.main.cluster.ResponseCompileIdsData;
import compilerxyz.main.cluster.ResponseCompilePut;
import compilerxyz.main.cluster.ResponseCompilePutData;
import compilerxyz.main.cluster.ResponseCompileRes;
import compilerxyz.main.cluster.ResponseCompileResData;
import compilerxyz.main.cluster.ResponseConfigIntern;
import compilerxyz.main.cluster.ResponseConfigInternData;
import compilerxyz.main.cluster.ResponseDiskKey;
import compilerxyz.main.cluster.ResponseDiskKeyData;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseFailedData;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.cluster.ResponseSourceData;
import compilerxyz.main.cluster.ResponseSourceGet;
import compilerxyz.main.cluster.ResponseSourceId;
import compilerxyz.main.cluster.ResponseSourceIdData;
import compilerxyz.main.cluster.ResponseSourceIds;
import compilerxyz.main.cluster.ResponseSourceIdsData;
import compilerxyz.main.cluster.ResponseSourceLocalMeta;
import compilerxyz.main.cluster.ResponseSourceSpec;
import compilerxyz.main.cluster.ResponseSourceSpecData;
import compilerxyz.main.cluster.ResponseSourceText;
import compilerxyz.main.cluster.ResponseSourceTextData;
import compilerxyz.main.cluster.ResponseTrace;
import compilerxyz.main.cluster.ResponseTraceData;
import compilerxyz.main.cluster.ResponseUniverseBegun;
import compilerxyz.main.cluster.ResponseUniverseFacts;
import compilerxyz.main.cluster.ResponseUniverseFactsData;
import compilerxyz.main.cluster.RoleClient;
import compilerxyz.main.cluster.RoleWorker;
import compilerxyz.main.cluster.SourceDataGotFailed;
import compilerxyz.main.cluster.SourceDataGotFailedData;
import compilerxyz.main.cluster.SourceDataGotOk;
import compilerxyz.main.cluster.SourceDataGotOkData;
import compilerxyz.main.cluster.SourceGotBundle;
import compilerxyz.main.cluster.SourceGotFailed;
import compilerxyz.main.cluster.SourceGotFailedData;
import compilerxyz.main.cluster.SourceGotModule;
import compilerxyz.main.cluster.SourceGotModuleData;
import compilerxyz.main.cluster.SourceNameData;
import compilerxyz.main.cluster.UniverseRunData;
import compilerxyz.main.eval.CompileConfigId;
import compilerxyz.main.eval.CompileConfigRegistry;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileTraceCodec;
import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.eval.QExprId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.gen.codec.SourceModuleCodec;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.langhelp.cache.CompileProductCodec;
import compilerxyz.main.langhelp.cache.UniverseFactsCodec;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.function.Function;

public final class ClusterControl implements AutoCloseable {
    private static final int DISK_KEY_BYTES = 32;
    private final CacheReal cache;
    private final Path diskKeys;
    private final ClusterServer server;
    private final ClusterScheduler scheduler;
    private final CompileProductCodec codec = new CompileProductCodec();
    private final UniverseFactsCodec factsCodec = new UniverseFactsCodec();
    private final CompileTraceCodec traceCodec = new CompileTraceCodec();
    private final Object lock = new Object();
    private final TMap<String, ClusterConn> clients = new TMap<>();
    private final TMap<String, ClusterConn> workers = new TMap<>();
    private final TMap<String, Semaphore> universeGates = new TMap<>();
    private final TList<UniverseOpen> universesOpen = new TList<>();
    private final TMap<String, CacheSession> rootsKept = new TMap<>();

    private record UniverseOpen(String client, CacheReal.UniverseRun run) {}

    public ClusterControl(
            CacheReal cache,
            Path diskKeys,
            ClusterKeys keys,
            TMap<String, ClusterServer.Member> members,
            String host,
            int port,
            ClusterEstimate.Options options)
            throws IOException {
        this.cache = cache;
        this.diskKeys = diskKeys;
        this.scheduler = new ClusterScheduler(cache, options);
        this.server = new ClusterServer(
                new ClusterTls(keys, ClusterServer.fingerprints(members)), members, host, port, Handler::new);
    }

    public int controlPort() {
        return server.serverPort();
    }

    public int controlRunningJobs() {
        return scheduler.schedulerRunningJobs();
    }

    public int controlQueuedJobs() {
        return scheduler.schedulerQueuedJobs();
    }

    public long controlParkedJobs() {
        return scheduler.schedulerParkedJobs();
    }

    private final class WorkerHandle implements ClusterScheduler.Worker {
        private final String key;
        private final String name;
        private final ClusterConn conn;

        WorkerHandle(String key, String name, ClusterConn conn) {
            this.key = key;
            this.name = name;
            this.conn = conn;
        }

        @Override
        public void workerRun(RequestJobRunData run) {
            Thread.ofVirtual().start(() -> {
                Response answer;
                try {
                    answer = conn.connRequest(new RequestJobRun(run));
                } catch (ClusterDisconnected e) {
                    scheduler.schedulerJobDispatchLost(key, run.job());
                    return;
                }
                switch (answer) {
                    case ResponseOk response -> {}
                    default ->
                        scheduler.schedulerJobRefused(key, run.job(), "worker " + name + " refused the job: " + answer);
                }
            });
        }

        @Override
        public void workerCancel(long job) {
            Thread.ofVirtual().start(() -> {
                try {
                    conn.connRequest(new RequestJobCancel(new RequestJobCancelData(job)));
                } catch (ClusterDisconnected e) {
                    System.err.println("control: cannot cancel job " + job + ", worker " + name + " left");
                }
            });
        }
    }

    private Semaphore universeGate(String universe) {
        synchronized (lock) {
            return universeGates.computeIfAbsentT(universe, k -> new Semaphore(1));
        }
    }

    private boolean universeClose(CacheReal.UniverseRun run, boolean abandon) {
        synchronized (lock) {
            var index = -1;
            for (int i = 0; i < universesOpen.size(); i++) {
                if (universesOpen.get(i).run.equals(run)) index = i;
            }
            if (index < 0) return false;
            universesOpen.removeAt(index);
            if (abandon) {
                cache.universeAbandon(run);
            } else {
                cache.universeComplete(run);
            }
            universeGates.getOpt(run.universe()).optUnwrap().release();
            return true;
        }
    }

    private static void sourcesOf(QExprId loc, TSet<SourceId> out) {
        out.add(loc.source());
        if (loc.site().optIsSome()) sourcesOf(loc.site().optUnwrap(), out);
    }

    private List<JsonNode> errorNodes(TList<ExprErr> errors) {
        var out = new ArrayList<JsonNode>();
        for (var error : errors) {
            out.add(ClusterJson.toNode(codec.compileProductCodecErrorsToValue(TList.of(error)))
                    .get(0));
        }
        return out;
    }

    private final class Handler implements ClusterHandler {
        private final ClusterServer.Peer peer;
        private final ClusterConn conn;

        Handler(ClusterServer.Peer peer, ClusterConn conn) {
            this.peer = peer;
            this.conn = conn;
            synchronized (lock) {
                switch (peer.role()) {
                    case RoleClient role -> clients.put(peer.fingerprint(), conn);
                    case RoleWorker role -> workers.put(peer.fingerprint(), conn);
                }
            }
        }

        private Response failed(String message) {
            return new ResponseFailed(new ResponseFailedData(message));
        }

        private Response withJob(long id, Function<ClusterScheduler.Job, Response> work) {
            ClusterScheduler.Job job;
            switch (scheduler.schedulerJobAcquire(id, peer.fingerprint())) {
                case Result.Err<ClusterScheduler.Job, String> result -> {
                    return failed(result.error());
                }
                case Result.Ok<ClusterScheduler.Job, String> result -> job = result.value();
            }
            try {
                return work.apply(job);
            } finally {
                scheduler.schedulerJobRelease(job);
            }
        }

        private CacheClient viewClient() {
            return new CacheClient(peer.fingerprint(), new LocalFilesCluster(conn));
        }

        private String rootKey(String path) {
            return peer.fingerprint() + "\n" + path;
        }

        private void rootForget(String path) {
            Opt<CacheSession> prior;
            synchronized (lock) {
                prior = rootsKept.getOpt(rootKey(path));
                rootsKept.remove(rootKey(path));
            }
            if (prior.optIsSome()) prior.optUnwrap().close();
        }

        private static Response compileIds(TList<CompileId> ids) {
            var out = new ArrayList<CompileIdData>();
            for (var id : ids) out.add(ClusterCodec.compileIdOut(id));
            return new ResponseCompileIds(new ResponseCompileIdsData(out));
        }

        private Response artifactGet(RequestArtifactGetData data) {
            var body = cache.artifactsGet(new ArtifactIdSource(ClusterCodec.compileIdIn(data.compile()), data.index()));
            return new ResponseArtifactGet(new ResponseArtifactGetData(
                    body.optIsSome()
                            ? Optional.of(ClusterJson.toNode(ArtifactJson.encodeArtifactBody(body.optUnwrap())))
                            : Optional.empty()));
        }

        @Override
        public Response clusterHandlerRequest(Request request) {
            return switch (peer.role()) {
                case RoleWorker role -> workerRequest(request);
                case RoleClient role -> clientRequest(request);
            };
        }

        Response clientRequest(Request request) {
            return switch (request) {
                case RequestBuild requestVariant -> build(requestVariant.value());
                case RequestArtifactGet requestVariant -> artifactGet(requestVariant.value());
                case RequestViewUnitsOf requestVariant ->
                    compileIds(cache.compilesUnitsOf(
                            new SourceId(requestVariant.value().source())));
                case RequestViewCompile requestVariant -> {
                    var res = cache.compilesGet(ClusterCodec.compileIdIn(requestVariant.value()));
                    yield new ResponseCompileRes(new ResponseCompileResData(
                            res.optIsSome()
                                    ? Optional.of(
                                            ClusterJson.toNode(codec.compileProductCodecResToValue(res.optUnwrap())))
                                    : Optional.empty()));
                }
                case RequestViewTrace requestVariant -> {
                    var entries = cache.compilesTraceGet(ClusterCodec.compileIdIn(requestVariant.value()));
                    yield new ResponseTrace(new ResponseTraceData(
                            entries.optIsSome()
                                    ? Optional.of(ClusterJson.toNode(
                                            traceCodec.compileTraceCodecToValue(entries.optUnwrap())))
                                    : Optional.empty()));
                }
                case RequestViewTraceUnits requestVariant -> compileIds(cache.compilesTraceUnits());
                case RequestViewDependencies requestVariant ->
                    compileIds(cache.compilesDependencies(ClusterCodec.compileIdIn(requestVariant.value())));
                case RequestViewSourceId requestVariant ->
                    new ResponseSourceId(new ResponseSourceIdData(cache.sourcesIdFor(
                                    viewClient(),
                                    SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                                            requestVariant.value().specKey()))
                            .value()));
                case RequestViewSourceSpec requestVariant -> {
                    var spec = cache.sourcesSpecOf(
                            new SourceId(requestVariant.value().source()));
                    yield new ResponseSourceSpec(new ResponseSourceSpecData(
                            spec.optIsSome()
                                    ? Optional.of(spec.optUnwrap().sourceSpecAbsoluteSpecKey())
                                    : Optional.empty()));
                }
                case RequestViewSourceText requestVariant ->
                    switch (cache.sourcesGetText(
                            viewClient(),
                            SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                                    requestVariant.value().specKey()))) {
                        case Result.Ok<String, String> result ->
                            new ResponseSourceText(new ResponseSourceTextData(result.value()));
                        case Result.Err<String, String> result -> failed(result.error());
                    };
                case RequestViewInvalidate requestVariant -> {
                    var paths = new TList<String>();
                    for (var path : requestVariant.value().paths()) paths.add(path);
                    var sources = new ArrayList<Long>();
                    for (var id : cache.compilesInvalidatePaths(viewClient(), paths)) sources.add(id.value());
                    yield new ResponseSourceIds(new ResponseSourceIdsData(sources));
                }
                case RequestViewPrepare requestVariant -> {
                    cache.compilesPrepare(viewClient());
                    yield new ResponseOk();
                }
                case RequestViewRootForget requestVariant -> {
                    rootForget(requestVariant.value().path());
                    yield new ResponseOk();
                }
                case RequestViewUniverseFacts requestVariant -> {
                    var universe = requestVariant.value().universe();
                    if (!CacheReal.universeNameValid(universe)) yield failed("invalid universe name: " + universe);
                    var gate = universeGate(universe);
                    gate.acquireUninterruptibly();
                    try {
                        yield switch (cache.universeLocked(universe, () -> cache.universeFacts(universe))) {
                            case Result.Ok<CacheReal.UniverseFacts, String> result ->
                                new ResponseUniverseFacts(new ResponseUniverseFactsData(
                                        ClusterJson.toNode(factsCodec.universeFactsCodecToValue(result.value()))));
                            case Result.Err<CacheReal.UniverseFacts, String> result -> failed(result.error());
                        };
                    } finally {
                        gate.release();
                    }
                }
                case RequestViewCollect requestVariant -> {
                    var collected = cache.cacheCollect();
                    yield new ResponseCollected(new ResponseCollectedData(collected.compiles(), collected.fetches()));
                }
                case RequestUniverseBegin requestVariant -> {
                    var universe = requestVariant.value().universe();
                    if (!CacheReal.universeNameValid(universe)) yield failed("invalid universe name: " + universe);
                    var gate = universeGate(universe);
                    gate.acquireUninterruptibly();
                    synchronized (lock) {
                        if (clients.getOpt(peer.fingerprint()).optIsNone()) {
                            gate.release();
                            yield failed("the client disconnected");
                        }
                        var run = cache.universeBegin(universe);
                        universesOpen.add(new UniverseOpen(peer.fingerprint(), run));
                        yield new ResponseUniverseBegun(new UniverseRunData(run.generation(), universe));
                    }
                }
                case RequestUniverseComplete requestVariant -> {
                    var run = new CacheReal.UniverseRun(
                            requestVariant.value().universe(),
                            requestVariant.value().generation());
                    synchronized (lock) {
                        var owned = false;
                        for (var entry : universesOpen) {
                            if (entry.run.equals(run) && entry.client.equals(peer.fingerprint())) owned = true;
                        }
                        if (!owned) yield failed("no open universe run " + run + " of this client");
                    }
                    if (!universeClose(run, false)) yield failed("no open universe run " + run);
                    yield new ResponseOk();
                }
                default -> failed("not a request a client may send");
            };
        }

        Response workerRequest(Request request) {
            return switch (request) {
                case RequestCapacity requestVariant -> {
                    scheduler.schedulerWorkerCapacity(
                            peer.fingerprint(),
                            new WorkerHandle(peer.fingerprint(), peer.name(), conn),
                            requestVariant.value().cores(),
                            requestVariant.value().memoryMb());
                    yield new ResponseOk();
                }
                case RequestWorkerStatus requestVariant -> {
                    scheduler.schedulerWorkerStatus(peer.fingerprint(), requestVariant.value());
                    yield new ResponseOk();
                }
                case RequestJobDone requestVariant -> {
                    scheduler.schedulerJobDone(peer.fingerprint(), requestVariant.value());
                    yield new ResponseOk();
                }
                case RequestSourceGet requestVariant ->
                    withJob(requestVariant.value().job(), job -> {
                        var spec = SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                                requestVariant.value().specKey());
                        var got = job.build.session.sourcesGet(new ImportRequest(
                                spec,
                                ClusterCodec.headersIn(requestVariant.value().headers())));
                        return new ResponseSourceGet(
                                switch (got) {
                                    case Result.Err<Sources.SourceResolved, String> result ->
                                        new SourceGotFailed(new SourceGotFailedData(result.error()));
                                    case Result.Ok<Sources.SourceResolved, String> result ->
                                        switch (result.value()) {
                                            case Sources.SourceResolved.Bundle resolved -> new SourceGotBundle();
                                            case Sources.SourceResolved.Module resolved ->
                                                new SourceGotModule(new SourceGotModuleData(
                                                        resolved.id().value(),
                                                        resolved.local().optIsSome()
                                                                ? Optional.of(ClusterCodec.localMetaOut(resolved.local()
                                                                        .optUnwrap()))
                                                                : Optional.empty(),
                                                        ClusterJson.toNode(
                                                                SourceModuleCodec.toValue(resolved.module()))));
                                        };
                                });
                    });
                case RequestSourceData requestVariant ->
                    withJob(requestVariant.value().job(), job -> {
                        var spec = SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                                requestVariant.value().specKey());
                        var got = job.build.session.sourcesGetData(new ImportRequest(
                                spec,
                                ClusterCodec.headersIn(requestVariant.value().headers())));
                        return new ResponseSourceData(
                                switch (got) {
                                    case Result.Err<Sources.SourceData, String> result ->
                                        new SourceDataGotFailed(new SourceDataGotFailedData(result.error()));
                                    case Result.Ok<Sources.SourceData, String> result ->
                                        new SourceDataGotOk(new SourceDataGotOkData(
                                                Base64.getEncoder()
                                                        .encodeToString(
                                                                result.value().bytes()),
                                                result.value().local().optIsSome()
                                                        ? Optional.of(ClusterCodec.localMetaOut(result.value()
                                                                .local()
                                                                .optUnwrap()))
                                                        : Optional.empty()));
                                });
                    });
                case RequestSourceLocalMeta requestVariant ->
                    withJob(
                            requestVariant.value().job(),
                            job -> new ResponseSourceLocalMeta(
                                    ClusterCodec.localMetaOut(job.build.session.sourcesLocalMeta(
                                            requestVariant.value().path()))));
                case RequestArtifactGet requestVariant -> artifactGet(requestVariant.value());
                case RequestArtifactSet requestVariant ->
                    withJob(requestVariant.value().job(), job -> {
                        cache.artifactsSet(
                                new ArtifactIdSource(
                                        ClusterCodec.compileIdIn(
                                                requestVariant.value().compile()),
                                        requestVariant.value().index()),
                                ArtifactJson.decodeArtifactBody(ClusterJson.fromNode(
                                        requestVariant.value().body())));
                        return new ResponseOk();
                    });
                case RequestConfigIntern requestVariant ->
                    withJob(
                            requestVariant.value().job(),
                            job -> new ResponseConfigIntern(new ResponseConfigInternData(cache.compileConfigsIntern(
                                            new CompileConfigId(
                                                    requestVariant.value().parent()),
                                            requestVariant.value().key(),
                                            new SourceId(requestVariant.value().minting()))
                                    .value())));
                case RequestDiskKey requestVariant -> {
                    var file = diskKeys.resolve(peer.fingerprint() + ".key");
                    try {
                        Files.createDirectories(diskKeys);
                        if (!Files.exists(file)) {
                            var bytes = new byte[DISK_KEY_BYTES];
                            new SecureRandom().nextBytes(bytes);
                            var partial = diskKeys.resolve(peer.fingerprint() + ".key.partial");
                            Files.writeString(partial, Base64.getEncoder().encodeToString(bytes));
                            Files.setPosixFilePermissions(partial, PosixFilePermissions.fromString("rw-------"));
                            Files.move(partial, file, StandardCopyOption.ATOMIC_MOVE);
                        }
                        yield new ResponseDiskKey(
                                new ResponseDiskKeyData(Files.readString(file).strip()));
                    } catch (IOException e) {
                        yield failed("cannot read or create the disk key: " + e.getMessage());
                    }
                }
                case RequestCompileGet requestVariant ->
                    withJob(
                            requestVariant.value().job(),
                            job -> new ResponseCompileGet(scheduler.schedulerCompileGet(
                                    job,
                                    ClusterCodec.compileIdIn(
                                            requestVariant.value().compile()))));
                case RequestCompilePut requestVariant ->
                    withJob(requestVariant.value().job(), job -> {
                        var id = ClusterCodec.compileIdIn(requestVariant.value().compile());
                        var product = codec.compileProductCodecFromValue(
                                ClusterJson.fromNode(requestVariant.value().product()));
                        var res = job.build.session.compilesGetOrCompute(
                                id,
                                SourceSpecAbsolute.sourceSpecAbsoluteParseKey(
                                        requestVariant.value().specKey()),
                                () -> product);
                        scheduler.schedulerCompilePut(job, id);
                        return new ResponseCompilePut(new ResponseCompilePutData(
                                ClusterJson.toNode(codec.compileProductCodecResToValue(res))));
                    });
                case RequestImportHints requestVariant ->
                    withJob(requestVariant.value().job(), job -> {
                        for (var key : requestVariant.value().specKeys()) {
                            var spec = SourceSpecAbsolute.sourceSpecAbsoluteParseKey(key);
                            Sources.SourceResolved.Module module;
                            switch (job.build.session.sourcesGet(ImportRequest.plain(spec))) {
                                case Result.Err<Sources.SourceResolved, String> result -> {
                                    continue;
                                }
                                case Result.Ok<Sources.SourceResolved, String> result -> {
                                    switch (result.value()) {
                                        case Sources.SourceResolved.Bundle resolved -> {
                                            continue;
                                        }
                                        case Sources.SourceResolved.Module resolved -> module = resolved;
                                    }
                                }
                            }
                            scheduler.schedulerHint(job, new CompileId(CompileConfigRegistry.ROOT, module.id()), key);
                        }
                        return new ResponseOk();
                    });
                case RequestCompileErrors requestVariant ->
                    withJob(requestVariant.value().job(), job -> {
                        var errors = job.build.session.compilesErrors(
                                ClusterCodec.compileIdIn(requestVariant.value().root()));
                        return new ResponseCompileErrors(new ResponseCompileErrorsData(errorNodes(errors)));
                    });
                default -> failed("not a request a worker may send");
            };
        }

        @Override
        public void clusterHandlerEvent(Event event) {
            switch (event) {
                case EventJobLog eventVariant -> {
                    var build =
                            scheduler.schedulerBuildOfJob(eventVariant.value().job());
                    if (build.optIsNone()) return;
                    Opt<ClusterConn> client;
                    synchronized (lock) {
                        client = clients.getOpt(build.optUnwrap().client);
                    }
                    if (client.optIsNone()) return;
                    try {
                        client.optUnwrap()
                                .connEvent(new EventLog(
                                        new EventLogData(eventVariant.value().line())));
                    } catch (ClusterDisconnected e) {
                        System.err.println("control: dropped a job log line, the client left");
                    }
                }
                default -> {}
            }
        }

        @Override
        public void clusterHandlerClosed() {
            switch (peer.role()) {
                case RoleWorker role -> {
                    synchronized (lock) {
                        workers.remove(peer.fingerprint());
                    }
                    scheduler.schedulerWorkerLeft(peer.fingerprint());
                }
                case RoleClient role -> {
                    var abandoned = new TList<CacheReal.UniverseRun>();
                    var kept = new TList<CacheSession>();
                    synchronized (lock) {
                        clients.remove(peer.fingerprint());
                        for (var entry : universesOpen) {
                            if (entry.client.equals(peer.fingerprint())) abandoned.add(entry.run);
                        }
                        var keptKeys = new TList<String>();
                        for (var key : rootsKept.keySet()) {
                            if (key.startsWith(peer.fingerprint() + "\n")) keptKeys.add(key);
                        }
                        for (var key : keptKeys) {
                            kept.add(rootsKept.getOpt(key).optUnwrap());
                            rootsKept.remove(key);
                        }
                    }
                    for (var run : abandoned) universeClose(run, true);
                    for (var session : kept) session.close();
                    scheduler.schedulerClientLeft(peer.fingerprint());
                }
            }
        }

        Response build(RequestBuildData data) {
            var client = viewClient();
            var credentials = ClusterCodec.credentialsIn(data.credentials());
            var path = data.path();
            var session = cache.cacheSession(client);
            var keep = false;
            try {
                Opt<CacheReal.UniverseRun> universeRun = Opt.none();
                if (data.universe().isPresent()) {
                    var run = new CacheReal.UniverseRun(
                            data.universe().get().universe(),
                            data.universe().get().generation());
                    synchronized (lock) {
                        var open = false;
                        for (var entry : universesOpen) {
                            if (entry.client.equals(peer.fingerprint()) && entry.run.equals(run)) open = true;
                        }
                        if (!open) return failed("no open universe run " + run);
                    }
                    universeRun = Opt.some(run);
                }
                session.compilesPrepare();
                var spec = new SourceSpecAbsolute.Local(path);
                Sources.SourceResolved.Module module;
                switch (session.sourcesGet(ImportRequest.plain(spec))) {
                    case Result.Err<Sources.SourceResolved, String> result -> {
                        return failed(result.error());
                    }
                    case Result.Ok<Sources.SourceResolved, String> result -> {
                        switch (result.value()) {
                            case Sources.SourceResolved.Module resolved -> module = resolved;
                            case Sources.SourceResolved.Bundle resolved -> {
                                return failed("entry point must be a source file, not a bundle: " + path);
                            }
                        }
                    }
                }
                var root = new CompileId(CompileConfigRegistry.ROOT, module.id());
                if (universeRun.optIsSome()) cache.universeRoot(universeRun.optUnwrap(), root);
                var build = scheduler.schedulerBuildStart(
                        peer.fingerprint(), session, credentials, root, spec.sourceSpecAbsoluteSpecKey());
                Opt<String> failure;
                try {
                    failure = build.done.get();
                    scheduler.schedulerBuildSettle(build);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return failed("interrupted");
                } catch (ExecutionException e) {
                    return failed("the build failed: " + e.getCause());
                }
                if (failure.optIsSome()) return failed(failure.optUnwrap());
                var res = cache.compilesLookup(session, root);
                var errors = session.compilesErrors(root);
                var sources = new TSet<SourceId>();
                for (var error : errors) sourcesOf(error.loc(), sources);
                var names = new ArrayList<SourceNameData>();
                for (var id : sources) {
                    var named = cache.sourcesSpecOf(id);
                    if (named.optIsNone()) continue;
                    names.add(new SourceNameData(id.value(), named.optUnwrap().sourceSpecAbsoluteSpecKey()));
                }
                keep = data.keep();
                return new ResponseBuilt(new ResponseBuiltData(
                        errorNodes(errors),
                        res.optIsSome()
                                ? Optional.of(ClusterJson.toNode(codec.compileProductCodecResToValue(res.optUnwrap())))
                                : Optional.empty(),
                        ClusterCodec.compileIdOut(root),
                        names));
            } finally {
                if (keep) {
                    rootForget(path);
                    synchronized (lock) {
                        rootsKept.put(rootKey(path), session);
                    }
                } else {
                    session.close();
                }
            }
        }
    }

    @Override
    public void close() {
        server.close();
        TList<ClusterConn> all;
        synchronized (lock) {
            all = new TList<>();
            for (var entry : workers.entrySet()) all.add(entry.getValue());
        }
        for (var conn : all) conn.close();
    }
}
