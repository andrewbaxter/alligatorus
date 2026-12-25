package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.artifact.Artifact;
import compilerxyz.main.cluster.RoleClient;
import compilerxyz.main.cluster.RoleWorker;
import compilerxyz.main.cluster.UniverseRunData;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.CompileResResult;
import compilerxyz.main.langhelp.LocalFilesDisk;
import compilerxyz.main.langhelp.UniverseClean;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cluster.CacheViewCluster;
import compilerxyz.main.langhelp.cluster.ClusterClient;
import compilerxyz.main.langhelp.cluster.ClusterControl;
import compilerxyz.main.langhelp.cluster.ClusterEstimate;
import compilerxyz.main.langhelp.cluster.ClusterJobContainerProcess;
import compilerxyz.main.langhelp.cluster.ClusterKeys;
import compilerxyz.main.langhelp.cluster.ClusterServer;
import compilerxyz.main.langhelp.cluster.ClusterWorker;
import compilerxyz.main.langhelp.serve.ServeCompiler;
import compilerxyz.main.langhelp.serve.ServeProtocol;
import compilerxyz.main.langhelp.serve.ServeWatcher;
import compilerxyz.main.langserver.AnnounceCompiled;
import compilerxyz.main.langserver.AnnounceSettled;
import compilerxyz.main.langserver.ClientMessage;
import compilerxyz.main.langserver.ClientMessageCodec;
import compilerxyz.main.langserver.RequestRoots;
import compilerxyz.main.langserver.RequestRootsData;
import compilerxyz.main.langserver.ServerMessageCodec;
import compilerxyz.main.langserver.ServerMessageEv;
import compilerxyz.main.langserver.ServerMessageRes;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0294ClusterBuildTest {
    private static final class Cluster implements AutoCloseable {
        final CacheReal cache;
        final ClusterControl control;
        final ClusterClient client;
        final TList<String> logs = new TList<>();

        final ClusterKeys controlKeys;
        final ClusterKeys workerKeys;
        final ClusterKeys otherKeys;
        ClusterWorker worker;

        Cluster(Path cacheDir) throws IOException {
            this(cacheDir, ClusterEstimate.Options.DEFAULT);
        }

        Cluster(Path cacheDir, ClusterEstimate.Options options) throws IOException {
            controlKeys = ClusterKeys.generate("control");
            workerKeys = ClusterKeys.generate("worker");
            var clientKeys = ClusterKeys.generate("client");
            otherKeys = ClusterKeys.generate("other");
            var members = new TMap<String, ClusterServer.Member>();
            members.put(workerKeys.clusterKeysFingerprint(), new ClusterServer.Member(new RoleWorker(), "w1"));
            members.put(clientKeys.clusterKeysFingerprint(), new ClusterServer.Member(new RoleClient(), "dev"));
            members.put(otherKeys.clusterKeysFingerprint(), new ClusterServer.Member(new RoleClient(), "other"));
            cache = new CacheReal(cacheDir);
            control = new ClusterControl(
                    cache, cacheDir.resolveSibling("disk-keys"), controlKeys, members, "127.0.0.1", 0, options);
            worker = newWorker();
            client = switch (ClusterClient.connect(
                    clientKeys,
                    "127.0.0.1",
                    control.controlPort(),
                    controlKeys.clusterKeysFingerprint(),
                    "dev",
                    LocalFilesDisk.INSTANCE,
                    line -> {
                        synchronized (logs) {
                            logs.add(line);
                        }
                    })) {
                case Result.Ok<ClusterClient, String> result -> result.value();
                case Result.Err<ClusterClient, String> result -> throw new AssertionError(result.error());
            };
        }

        ClusterClient otherClient() {
            return switch (ClusterClient.connect(
                    otherKeys,
                    "127.0.0.1",
                    control.controlPort(),
                    controlKeys.clusterKeysFingerprint(),
                    "other",
                    LocalFilesDisk.INSTANCE,
                    line -> {})) {
                case Result.Ok<ClusterClient, String> result -> result.value();
                case Result.Err<ClusterClient, String> result -> throw new AssertionError(result.error());
            };
        }

        ClusterWorker newWorker() {
            return switch (ClusterWorker.connect(
                    workerKeys,
                    "127.0.0.1",
                    control.controlPort(),
                    controlKeys.clusterKeysFingerprint(),
                    "w1",
                    ClusterJobContainerProcess.INSTANCE)) {
                case Result.Ok<ClusterWorker, String> result -> result.value();
                case Result.Err<ClusterWorker, String> result -> throw new AssertionError(result.error());
            };
        }

        Result<ClusterClient.Built, String> tryBuild(Path root) {
            return client.clientBuild(root.toString(), Opt.none(), Helpers.emptyImportCredentials());
        }

        ClusterClient.Built build(Path root) {
            return build(root, Opt.none());
        }

        void awaitIdle() throws InterruptedException {
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (control.controlRunningJobs() > 0
                    || control.controlQueuedJobs() > 0
                    || worker.workerRunningJobs() > 0) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("jobs still in flight: scheduler running " + control.controlRunningJobs()
                            + ", queued " + control.controlQueuedJobs() + ", worker running "
                            + worker.workerRunningJobs());
                }
                Thread.sleep(50);
            }
        }

        ClusterClient.Built build(Path root, Opt<UniverseRunData> universe) {
            return switch (client.clientBuild(root.toString(), universe, Helpers.emptyImportCredentials())) {
                case Result.Ok<ClusterClient.Built, String> result -> result.value();
                case Result.Err<ClusterClient.Built, String> result -> {
                    synchronized (logs) {
                        throw new AssertionError(result.error() + "\njob logs:\n" + String.join("\n", logs));
                    }
                }
            };
        }

        @Override
        public void close() {
            client.close();
            worker.close();
            control.close();
            cache.close();
        }
    }

    private static Path writeSlowProject(Path tmp, int seconds) throws IOException {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(
                        e.call(
                                mb.log(),
                                e.callM0(
                                        e.call(
                                                mb.builtin("exec"),
                                                e.rec(
                                                        e.p("command", e.s("sleep")),
                                                        e.p("args", e.strList(e.s(Integer.toString(seconds)))),
                                                        e.p(
                                                                "env",
                                                                e.mapNew(
                                                                        mb.typesString(),
                                                                        mb.typesString(),
                                                                        new TestMbShorthand.P[] {})),
                                                        e.p(
                                                                "files",
                                                                e.mapNew(
                                                                        mb.typesString(),
                                                                        e.call(mb.typesArray(), mb.typesByte()),
                                                                        new TestMbShorthand.P[] {})),
                                                        e.p("success_codes", e.optNone(e.listType(mb.typesInt()))),
                                                        e.p(
                                                                "nixpkgs",
                                                                e.optNone(mb.builtin("types", "exec_nixpkgs"))))),
                                        "stdout")),
                        mb.return_(mb.str("lib"))));
        var entry = new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str("lib.at")));
        Helpers.writeModule(
                src.resolve("root.at"),
                TList.of(
                        mb.call(mb.log(), mb.field(mb.importRecord(TList.of(entry)), mb.str("v"))),
                        mb.return_(mb.str("root"))));
        return src;
    }

    private static TList<String> outcomes(CacheReal cache, Path module) {
        var out = new TList<String>();
        for (var sample :
                cache.resourcesSamples(new SourceSpecAbsolute.Local(module.toString()).sourceSpecAbsoluteSpecKey())) {
            out.add(sample.outcome());
        }
        return out;
    }

    private static Path writeProject(Path tmp) throws IOException {
        var mb = new TestMb();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        Helpers.writeModule(src.resolve("lib.at"), TList.of(mb.return_(mb.str("lib"))));
        var entry = new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str("lib.at")));
        for (var name : new String[] {"root.at", "root2.at"}) {
            Helpers.writeModule(
                    src.resolve(name),
                    TList.of(
                            mb.call(mb.log(), mb.field(mb.importRecord(TList.of(entry)), mb.str("v"))),
                            mb.return_(mb.str(name))));
        }
        var missing = new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str("missing.at")));
        Helpers.writeModule(
                src.resolve("bad.at"), TList.of(mb.return_(mb.field(mb.importRecord(TList.of(missing)), mb.str("v")))));
        return src;
    }

    @Test
    public void test02940BuildsThroughAWorker(@TempDir Path tmp) throws IOException {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var built = cluster.build(src.resolve("root.at"));
            assertTrue(built.errors().isEmpty(), "errors: " + built.errors());
            var res = built.res().optUnwrap();
            assertEquals("lib", res.logs().get(0).message());
            switch (res.result()) {
                case CompileResResult.Ok result -> assertTrue(result.artifact().optIsSome());
                case CompileResResult.Err result -> throw new AssertionError(result.errors());
            }
            var again = cluster.build(src.resolve("root.at"));
            assertEquals(res.startMs(), again.res().optUnwrap().startMs(), "the second build is a cache hit");
        }
    }

    @Test
    public void test02941ReportsErrorsWithSourceNames(@TempDir Path tmp) throws IOException {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var built = cluster.build(src.resolve("bad.at"));
            assertFalse(built.errors().isEmpty());
            var named = built.sources().getOpt(built.errors().get(0).loc().source());
            assertEquals(
                    Opt.some(new SourceSpecAbsolute.Local(src.resolve("bad.at").toString())), named);
        }
    }

    @Test
    public void test02943UniverseRunsSpanBuilds(@TempDir Path tmp) throws IOException {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            UniverseRunData run;
            switch (cluster.client.clientUniverseBegin("suite")) {
                case Result.Ok<UniverseRunData, String> result -> run = result.value();
                case Result.Err<UniverseRunData, String> result -> throw new AssertionError(result.error());
            }
            cluster.build(src.resolve("root.at"), Opt.some(run));
            cluster.build(src.resolve("root2.at"), Opt.some(run));
            assertEquals(Opt.none(), cluster.client.clientUniverseComplete(run));
            switch (cluster.cache.universeFacts("suite")) {
                case Result.Ok<CacheReal.UniverseFacts, String> result ->
                    assertEquals(3, TList.from(result.value().compiles()).size(), "two roots and the shared import");
                case Result.Err<CacheReal.UniverseFacts, String> result -> throw new AssertionError(result.error());
            }
            var artifact = cluster.build(src.resolve("root.at")).res().optUnwrap();
            switch (artifact.result()) {
                case CompileResResult.Ok result -> {
                    var body = switch (result.artifact().optUnwrap()) {
                        case Artifact.Ref artifactVariant -> cluster.client.artifactsGet(artifactVariant.id());
                        case Artifact.Inline artifactVariant -> Opt.some(artifactVariant.body());
                    };
                    assertTrue(body.optIsSome(), "the client reads artifacts through the control node");
                }
                case CompileResResult.Err result -> throw new AssertionError(result.errors());
            }
        }
    }

    @Test
    public void test02944ViewAndCleanOverTheCluster(@TempDir Path tmp) throws IOException {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var view = new CacheViewCluster(cluster.client, Helpers.emptyImportCredentials());
            view.cacheViewPrepare();
            var rootPath = src.resolve("root.at").toString();
            CompileId root;
            switch (view.cacheViewCompileRoot(rootPath)) {
                case Result.Ok<CompileId, String> result -> root = result.value();
                case Result.Err<CompileId, String> result -> throw new AssertionError(result.error());
            }
            assertEquals(root.source(), view.cacheViewSourceId(new SourceSpecAbsolute.Local(rootPath)));
            assertEquals(Opt.some(new SourceSpecAbsolute.Local(rootPath)), view.cacheViewSourceSpec(root.source()));
            assertEquals(
                    "lib", view.cacheViewCompile(root).optUnwrap().logs().get(0).message());
            assertEquals(1, view.cacheViewDependencies(root).size());
            assertTrue(view.cacheViewTrace(root).optIsSome());
            assertTrue(TList.from(view.cacheViewTraceUnits()).size() >= 2);
            assertEquals(
                    TList.of(root).toString(),
                    view.cacheViewUnitsOf(root.source()).toString());
            assertTrue(view.cacheViewSourceText(new SourceSpecAbsolute.Local(rootPath))
                    .resultIsOk());
            CompileId bad;
            switch (view.cacheViewCompileRoot(src.resolve("bad.at").toString())) {
                case Result.Ok<CompileId, String> result -> bad = result.value();
                case Result.Err<CompileId, String> result -> throw new AssertionError(result.error());
            }
            var badRes = view.cacheViewCompile(bad).optUnwrap();
            switch (badRes.result()) {
                case CompileResResult.Err result -> assertFalse(result.errors().isEmpty());
                case CompileResResult.Ok result -> throw new AssertionError("bad.at compiled without errors");
            }
            view.cacheViewRootForget(src.resolve("bad.at").toString());
            var invalidated =
                    view.cacheViewInvalidatePaths(TList.of(src.resolve("lib.at").toString()));
            assertEquals(2, invalidated.size(), "lib and its importer");
            UniverseRunData run;
            switch (cluster.client.clientUniverseBegin("clean")) {
                case Result.Ok<UniverseRunData, String> result -> run = result.value();
                case Result.Err<UniverseRunData, String> result -> throw new AssertionError(result.error());
            }
            cluster.build(src.resolve("root.at"), Opt.some(run));
            assertEquals(Opt.none(), cluster.client.clientUniverseComplete(run));
            switch (UniverseClean.universeClean(view, "clean", TList.of(src))) {
                case Result.Ok<UniverseClean.Cleaned, String> result -> {
                    var unreachable = 0;
                    for (var finding : result.value().findings()) {
                        switch (finding) {
                            case UniverseClean.Finding.Unreachable findingVariant -> unreachable++;
                            default -> {}
                        }
                    }
                    assertEquals(
                            2, unreachable, "root2 and bad: " + result.value().findings());
                }
                case Result.Err<UniverseClean.Cleaned, String> result -> throw new AssertionError(result.error());
            }
        }
    }

    @Test
    public void test02945NoGhostJobsAfterHints(@TempDir Path tmp) throws Exception {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            cluster.build(src.resolve("root.at"));
            cluster.awaitIdle();
            assertEquals(0, cluster.control.controlRunningJobs());
        }
    }

    @Test
    public void test02946RootParksBehindAHintedImport(@TempDir Path tmp) throws Exception {
        var src = writeSlowProject(tmp, 3);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            for (var name : new String[] {"root.at", "lib.at"}) {
                cluster.cache.resourcesRecord(
                        new SourceSpecAbsolute.Local(src.resolve(name).toString()).sourceSpecAbsoluteSpecKey(),
                        new CacheReal.ResourceSample(100, 10, 10, "ok"));
            }
            var built = cluster.build(src.resolve("root.at"));
            assertTrue(built.errors().isEmpty(), "errors: " + built.errors());
            assertEquals("lib", built.res().optUnwrap().logs().get(0).message());
            assertTrue(cluster.control.controlParkedJobs() > 0, "root should have parked behind lib");
            assertEquals(
                    TList.of("ok", "ok").toString(),
                    outcomes(cluster.cache, src.resolve("root.at")).toString(),
                    "only the successful run is a sample; the parked run measured nothing about the module");
            cluster.awaitIdle();
        }
    }

    @Test
    public void test02947OomRetriesWithMoreHeap(@TempDir Path tmp) throws Exception {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var digits = new SourceExpr[10];
        for (int i = 0; i < 10; i++) digits[i] = e.s(Integer.toString(i));
        Helpers.writeModule(
                src.resolve("big.at"),
                TList.of(
                        e.let("big", e.s("x".repeat(256 * 1024))),
                        e.let("digits", e.strList(digits)),
                        e.let("out", e.listNew(mb.typesString())),
                        e.foreach(
                                e.v("digits"),
                                "a",
                                e.foreach(
                                        e.v("digits"),
                                        "b",
                                        e.foreach(
                                                e.v("digits"),
                                                "c",
                                                e.push(e.v("out"), e.cat(e.v("big"), e.v("a"), e.v("b"), e.v("c")))))),
                        mb.return_(mb.str("big"))));
        try (var cluster = new Cluster(tmp.resolve("cache"), new ClusterEstimate.Options(32, 30L * 60 * 1000, 200))) {
            cluster.cache.resourcesRecord(
                    new SourceSpecAbsolute.Local(src.resolve("big.at").toString()).sourceSpecAbsoluteSpecKey(),
                    new CacheReal.ResourceSample(8, 10, 10, "ok"));
            var built = cluster.build(src.resolve("big.at"));
            assertTrue(built.errors().isEmpty(), "errors: " + built.errors());
            var outcomes = outcomes(cluster.cache, src.resolve("big.at"));
            assertTrue(outcomes.contains("oom"), "a 32 MB heap must run out: " + outcomes);
            assertEquals("ok", outcomes.get(outcomes.size() - 1), outcomes.toString());
            cluster.awaitIdle();
        }
    }

    @Test
    public void test02948DeadlineKillsTheJob(@TempDir Path tmp) throws Exception {
        var src = writeSlowProject(tmp, 30);
        try (var cluster = new Cluster(tmp.resolve("cache"), new ClusterEstimate.Options(512, 2000, 200))) {
            switch (cluster.tryBuild(src.resolve("root.at"))) {
                case Result.Ok<ClusterClient.Built, String> result -> throw new AssertionError("built: " + result);
                case Result.Err<ClusterClient.Built, String> result ->
                    assertTrue(result.error().contains("deadline"), result.error());
            }
            cluster.awaitIdle();
        }
    }

    @Test
    public void test02949WorkerLossRequeuesItsJobs(@TempDir Path tmp) throws Exception {
        var src = writeSlowProject(tmp, 4);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var build = CompletableFuture.supplyAsync(() -> cluster.tryBuild(src.resolve("root.at")));
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (cluster.worker.workerRunningJobs() == 0) {
                if (System.nanoTime() > deadline) throw new AssertionError("no job started");
                Thread.sleep(50);
            }
            cluster.worker.close();
            cluster.worker = cluster.newWorker();
            switch (build.get(120, TimeUnit.SECONDS)) {
                case Result.Ok<ClusterClient.Built, String> result ->
                    assertEquals(
                            "lib",
                            result.value().res().optUnwrap().logs().get(0).message());
                case Result.Err<ClusterClient.Built, String> result -> throw new AssertionError(result.error());
            }
            cluster.awaitIdle();
        }
    }

    @Test
    public void test0294aClientLossCancelsItsJobs(@TempDir Path tmp) throws Exception {
        var src = writeSlowProject(tmp, 30);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var build = CompletableFuture.supplyAsync(() -> cluster.tryBuild(src.resolve("root.at")));
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (cluster.worker.workerRunningJobs() == 0) {
                if (System.nanoTime() > deadline) throw new AssertionError("no job started");
                Thread.sleep(50);
            }
            cluster.client.close();
            assertTrue(build.get(30, TimeUnit.SECONDS).resultIsErr());
            cluster.awaitIdle();
        }
    }

    @Test
    public void test02942ConcurrentRootsShareTheImport(@TempDir Path tmp) throws Exception {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var first = CompletableFuture.supplyAsync(() -> cluster.build(src.resolve("root.at")));
            var second = CompletableFuture.supplyAsync(() -> cluster.build(src.resolve("root2.at")));
            var a = first.get(120, TimeUnit.SECONDS);
            var b = second.get(120, TimeUnit.SECONDS);
            assertTrue(a.errors().isEmpty(), "errors: " + a.errors());
            assertTrue(b.errors().isEmpty(), "errors: " + b.errors());
            assertEquals("lib", a.res().optUnwrap().logs().get(0).message());
            assertEquals("lib", b.res().optUnwrap().logs().get(0).message());
        }
    }

    @Test
    public void test0294bWholeWorkerWhenTheEstimateExceedsTheFleet(@TempDir Path tmp) throws Exception {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var key = new SourceSpecAbsolute.Local(src.resolve("root.at").toString()).sourceSpecAbsoluteSpecKey();
            cluster.cache.resourcesRecord(key, new CacheReal.ResourceSample(1L << 40, 10, 10, "ok"));
            var built = cluster.build(src.resolve("root.at"));
            assertTrue(built.errors().isEmpty(), "errors: " + built.errors());
            var samples = cluster.cache.resourcesSamples(key);
            assertEquals(2, samples.size());
            assertEquals("ok", samples.get(1).outcome());
            assertTrue(samples.get(1).peakMb() < 1L << 20, "the whole-worker run recorded what it really used");
            cluster.awaitIdle();
        }
    }

    @Test
    public void test0294cUniverseReadsWaitForAnotherClientsRun(@TempDir Path tmp) throws Exception {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"));
                var other = cluster.otherClient()) {
            UniverseRunData run;
            switch (cluster.client.clientUniverseBegin("shared")) {
                case Result.Ok<UniverseRunData, String> result -> run = result.value();
                case Result.Err<UniverseRunData, String> result -> throw new AssertionError(result.error());
            }
            cluster.build(src.resolve("root.at"), Opt.some(run));
            var view = new CacheViewCluster(other, Helpers.emptyImportCredentials());
            var facts = CompletableFuture.supplyAsync(() -> view.cacheViewUniverseFacts("shared"));
            Thread.sleep(300);
            assertFalse(facts.isDone(), "the other client's read waits for the open run");
            assertEquals(Opt.none(), cluster.client.clientUniverseComplete(run));
            switch (facts.get(20, TimeUnit.SECONDS)) {
                case Result.Ok<CacheReal.UniverseFacts, String> result ->
                    assertEquals(2, TList.from(result.value().compiles()).size(), "root and its import");
                case Result.Err<CacheReal.UniverseFacts, String> result -> throw new AssertionError(result.error());
            }
        }
    }

    @Test
    public void test0294dImportCycleAcrossJobsIsAnError(@TempDir Path tmp) throws Exception {
        var mb = new TestMb();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        for (var pair : new String[][] {{"a.at", "b.at"}, {"b.at", "a.at"}}) {
            var entry = new SourceExpr.RecordEntry(mb.str("v"), mb.sourceLocal(mb.str(pair[1])));
            Helpers.writeModule(
                    src.resolve(pair[0]),
                    TList.of(
                            mb.call(mb.log(), mb.field(mb.importRecord(TList.of(entry)), mb.str("v"))),
                            mb.return_(mb.str(pair[0]))));
        }
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var built = cluster.build(src.resolve("a.at"));
            assertFalse(built.errors().isEmpty(), "an import cycle is reported, not waited for");
            cluster.awaitIdle();
        }
    }

    @Test
    public void test0294eServeOverTheCluster(@TempDir Path tmp) throws Exception {
        var src = writeProject(tmp);
        try (var cluster = new Cluster(tmp.resolve("cache"))) {
            var stdin = new PipedInputStream(1 << 16);
            var toServer = new PrintWriter(new PipedOutputStream(stdin), true, StandardCharsets.UTF_8);
            var stdoutIn = new PipedInputStream(1 << 20);
            var protocol = new ServeProtocol(stdin, new PipedOutputStream(stdoutIn));
            var fromServer = new BufferedReader(new InputStreamReader(stdoutIn, StandardCharsets.UTF_8));
            try (var watcher = new ServeWatcher(src)) {
                var compiler = new ServeCompiler(
                        src, new CacheViewCluster(cluster.client, Helpers.emptyImportCredentials()), watcher, protocol);
                var thread = new Thread(compiler::compilerRun);
                thread.start();
                var reader = new Thread(() -> {
                    while (true) {
                        var message = protocol.protocolRead();
                        if (message.optIsNone()) {
                            compiler.compilerPost(new ServeCompiler.Job.Stop());
                            return;
                        }
                        compiler.compilerPost(new ServeCompiler.Job.Message(message.optUnwrap()));
                    }
                });
                reader.setDaemon(true);
                reader.start();
                toServer.println(ClientMessageCodec.toValue(
                                new ClientMessage(1, new RequestRoots(new RequestRootsData(List.of("root.at")))))
                        .toString());
                var compiled = 0;
                var settled = false;
                while (!settled) {
                    var line = fromServer.readLine();
                    if (line == null) throw new AssertionError("server output ended");
                    switch (ServerMessageCodec.deserialize(line)) {
                        case ServerMessageEv message -> {
                            switch (message.value().ev()) {
                                case AnnounceCompiled announce -> compiled++;
                                case AnnounceSettled announce -> settled = true;
                                default -> {}
                            }
                        }
                        case ServerMessageRes message -> {}
                    }
                }
                assertEquals(2, compiled, "the root and its import were announced from the control node's cache");
                toServer.close();
                thread.join(20_000);
                assertFalse(thread.isAlive(), "the server stops when its input ends");
            }
        }
    }
}
