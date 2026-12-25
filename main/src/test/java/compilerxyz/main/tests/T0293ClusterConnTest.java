package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.EventLog;
import compilerxyz.main.cluster.EventLogData;
import compilerxyz.main.cluster.FileStatAbsent;
import compilerxyz.main.cluster.FileStatFile;
import compilerxyz.main.cluster.FileStatFileData;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestFileStat;
import compilerxyz.main.cluster.RequestFileStatData;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseFileStats;
import compilerxyz.main.cluster.ResponseFileStatsData;
import compilerxyz.main.cluster.Role;
import compilerxyz.main.cluster.RoleClient;
import compilerxyz.main.cluster.RoleWorker;
import compilerxyz.main.langhelp.cluster.ClusterConn;
import compilerxyz.main.langhelp.cluster.ClusterDisconnected;
import compilerxyz.main.langhelp.cluster.ClusterHandler;
import compilerxyz.main.langhelp.cluster.ClusterKeys;
import compilerxyz.main.langhelp.cluster.ClusterProtocol;
import compilerxyz.main.langhelp.cluster.ClusterServer;
import compilerxyz.main.langhelp.cluster.ClusterTls;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0293ClusterConnTest {
    private static final class Recorder implements ClusterHandler {
        final TList<Request> requests = new TList<>();
        final TList<Event> events = new TList<>();
        final CountDownLatch closed = new CountDownLatch(1);
        final CountDownLatch eventSeen = new CountDownLatch(1);
        final Response answer;

        Recorder(Response answer) {
            this.answer = answer;
        }

        @Override
        public Response clusterHandlerRequest(Request request) {
            synchronized (requests) {
                requests.add(request);
            }
            return answer;
        }

        @Override
        public void clusterHandlerEvent(Event event) {
            synchronized (events) {
                events.add(event);
            }
            eventSeen.countDown();
        }

        @Override
        public void clusterHandlerClosed() {
            closed.countDown();
        }
    }

    private static TSet<String> only(String fingerprint) {
        var out = new TSet<String>();
        out.add(fingerprint);
        return out;
    }

    private static Result<ClusterConn, String> dial(
            ClusterKeys self, ClusterKeys control, int port, Role role, ClusterHandler handler) {
        return ClusterConn.dial(
                new ClusterTls(self, only(control.clusterKeysFingerprint())), "127.0.0.1", port, role, "peer", handler);
    }

    @Test
    public void test02930KeysRoundTrip(@TempDir Path tmp) throws IOException {
        var keys = ClusterKeys.generate("alligatorus");
        keys.clusterKeysWrite(tmp);
        switch (ClusterKeys.read(tmp)) {
            case Result.Ok<ClusterKeys, String> result ->
                assertEquals(keys.clusterKeysFingerprint(), result.value().clusterKeysFingerprint());
            case Result.Err<ClusterKeys, String> result -> throw new AssertionError(result.error());
        }
        assertEquals(64, keys.clusterKeysFingerprint().length());
    }

    @Test
    public void test02931RequestsBothWaysAndEvents() throws Exception {
        var control = ClusterKeys.generate("control");
        var worker = ClusterKeys.generate("worker");
        var members = new TMap<String, ClusterServer.Member>();
        members.put(worker.clusterKeysFingerprint(), new ClusterServer.Member(new RoleWorker(), "w1"));
        var serverSide = new Recorder(new ResponseFileStats(new ResponseFileStatsData(List.of(new FileStatAbsent()))));
        var accepted = new CompletableFuture<ClusterConn>();
        var peers = new TList<ClusterServer.Peer>();
        try (var server = new ClusterServer(
                new ClusterTls(control, ClusterServer.fingerprints(members)), members, "127.0.0.1", 0, (peer, conn) -> {
                    peers.add(peer);
                    accepted.complete(conn);
                    return serverSide;
                })) {
            var clientSide = new Recorder(new ResponseFileStats(
                    new ResponseFileStatsData(List.of(new FileStatFile(new FileStatFileData(42))))));
            ClusterConn conn;
            switch (dial(worker, control, server.serverPort(), new RoleWorker(), clientSide)) {
                case Result.Ok<ClusterConn, String> result -> conn = result.value();
                case Result.Err<ClusterConn, String> result -> throw new AssertionError(result.error());
            }
            try (conn) {
                var answer = conn.connRequest(new RequestFileStat(new RequestFileStatData(List.of("/a"))));
                assertEquals(new ResponseFileStats(new ResponseFileStatsData(List.of(new FileStatAbsent()))), answer);
                var serverConn = accepted.get(10, TimeUnit.SECONDS);
                assertEquals(worker.clusterKeysFingerprint(), peers.get(0).fingerprint());
                assertEquals("w1", peers.get(0).name());
                var back = serverConn.connRequest(new RequestFileStat(new RequestFileStatData(List.of("/b"))));
                assertEquals(
                        new ResponseFileStats(
                                new ResponseFileStatsData(List.of(new FileStatFile(new FileStatFileData(42))))),
                        back);
                assertEquals(1, serverSide.requests.size());
                assertEquals(1, clientSide.requests.size());
                conn.connEvent(new EventLog(new EventLogData("hello")));
                assertTrue(serverSide.eventSeen.await(10, TimeUnit.SECONDS));
                assertEquals(new EventLog(new EventLogData("hello")), serverSide.events.get(0));
                serverConn.close();
                assertTrue(clientSide.closed.await(10, TimeUnit.SECONDS));
                assertThrows(
                        ClusterDisconnected.class,
                        () -> conn.connRequest(new RequestFileStat(new RequestFileStatData(List.of("/c")))));
            }
        }
    }

    @Test
    public void test02932RefusesStrangersAndWrongRoles() throws Exception {
        var control = ClusterKeys.generate("control");
        var worker = ClusterKeys.generate("worker");
        var stranger = ClusterKeys.generate("stranger");
        var members = new TMap<String, ClusterServer.Member>();
        members.put(worker.clusterKeysFingerprint(), new ClusterServer.Member(new RoleWorker(), "w1"));
        try (var server = new ClusterServer(
                new ClusterTls(control, ClusterServer.fingerprints(members)),
                members,
                "127.0.0.1",
                0,
                (peer, conn) -> new Recorder(
                        new ResponseFileStats(new ResponseFileStatsData(List.of(new FileStatAbsent())))))) {
            var handler = new Recorder(new ResponseFileStats(new ResponseFileStatsData(List.of(new FileStatAbsent()))));
            assertTrue(dial(stranger, control, server.serverPort(), new RoleWorker(), handler)
                    .resultIsErr());
            assertTrue(dial(worker, control, server.serverPort(), new RoleClient(), handler)
                    .resultIsErr());
            var otherProtocol = ClusterConn.dialVersions(
                    new ClusterTls(worker, only(control.clusterKeysFingerprint())),
                    "127.0.0.1",
                    server.serverPort(),
                    new RoleWorker(),
                    "peer",
                    ClusterProtocol.VERSION + 1,
                    ClusterProtocol.FORMAT,
                    handler);
            switch (otherProtocol) {
                case Result.Err<ClusterConn, String> result ->
                    assertTrue(result.error().contains("protocol version"), result.error());
                case Result.Ok<ClusterConn, String> result -> throw new AssertionError("another protocol was admitted");
            }
            var otherFormat = ClusterConn.dialVersions(
                    new ClusterTls(worker, only(control.clusterKeysFingerprint())),
                    "127.0.0.1",
                    server.serverPort(),
                    new RoleWorker(),
                    "peer",
                    ClusterProtocol.VERSION,
                    ClusterProtocol.FORMAT + 1,
                    handler);
            switch (otherFormat) {
                case Result.Err<ClusterConn, String> result ->
                    assertTrue(result.error().contains("payload format"), result.error());
                case Result.Ok<ClusterConn, String> result -> throw new AssertionError("another format was admitted");
            }
            var impostor = ClusterKeys.generate("impostor");
            assertTrue(ClusterConn.dial(
                            new ClusterTls(worker, only(impostor.clusterKeysFingerprint())),
                            "127.0.0.1",
                            server.serverPort(),
                            new RoleWorker(),
                            "peer",
                            handler)
                    .resultIsErr());
        }
    }
}
