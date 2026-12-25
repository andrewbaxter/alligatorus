package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.cluster.RoleClient;
import compilerxyz.main.cluster.RoleWorker;
import compilerxyz.main.langhelp.cluster.ClusterConfig;
import compilerxyz.main.langhelp.cluster.ClusterJobContainerCgroup;
import compilerxyz.main.langhelp.cluster.ClusterJobContainerProcess;
import compilerxyz.main.langhelp.cluster.ClusterServer;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0295ClusterConfigTest {
    @Test
    public void test02950ControlConfig(@TempDir Path tmp) throws IOException {
        var file = tmp.resolve("control.json");
        Files.writeString(file, """
                {"listen": {"host": "0.0.0.0", "port": 7301}, "keys": "keys", "cache": "/var/lib/alligatorus/cache",
                 "disk_keys": "disk-keys",
                 "members": [{"fingerprint": "aa", "role": "worker", "name": "w1"},
                             {"fingerprint": "bb", "role": "client", "name": "dev"}]}
                """);
        switch (ClusterConfig.readControl(file)) {
            case Result.Ok<ClusterConfig.Control, String> result -> {
                var config = result.value();
                assertEquals("0.0.0.0", config.host());
                assertEquals(7301, config.port());
                assertEquals(tmp.resolve("keys"), config.keys());
                assertEquals(Path.of("/var/lib/alligatorus/cache"), config.cache());
                assertEquals(tmp.resolve("disk-keys"), config.diskKeys());
                assertEquals(
                        Opt.some(new ClusterServer.Member(new RoleWorker(), "w1")),
                        config.members().getOpt("aa"));
                assertEquals(
                        Opt.some(new ClusterServer.Member(new RoleClient(), "dev")),
                        config.members().getOpt("bb"));
            }
            case Result.Err<ClusterConfig.Control, String> result -> throw new AssertionError(result.error());
        }
        Files.writeString(file, """
                {"listen": {"host": "0.0.0.0", "port": 7301}, "keys": "keys", "cache": "c", "disk_keys": "d",
                 "members": [{"fingerprint": "aa", "role": "boss", "name": "w1"}]}
                """);
        assertTrue(ClusterConfig.readControl(file).resultIsErr());
    }

    @Test
    public void test02951PeerConfig(@TempDir Path tmp) throws IOException {
        var file = tmp.resolve("worker.json");
        Files.writeString(file, """
                {"control": {"host": "control.example", "port": 7301, "fingerprint": "cc"}, "keys": "./keys",
                 "name": "w1"}
                """);
        switch (ClusterConfig.readPeer(file)) {
            case Result.Ok<ClusterConfig.Peer, String> result -> {
                assertEquals("control.example", result.value().host());
                assertEquals(7301, result.value().port());
                assertEquals("cc", result.value().fingerprint());
                assertEquals(tmp.resolve("keys"), result.value().keys());
                assertEquals("w1", result.value().name());
            }
            case Result.Err<ClusterConfig.Peer, String> result -> throw new AssertionError(result.error());
        }
        assertTrue(ClusterConfig.readPeer(tmp.resolve("missing.json")).resultIsErr());
    }

    @Test
    public void test02952WorkerConfig(@TempDir Path tmp) throws IOException {
        var file = tmp.resolve("worker.json");
        Files.writeString(file, """
                {"control": {"host": "control.example", "port": 7301, "fingerprint": "cc"}, "keys": "./keys",
                 "name": "w1", "jobs": {"isolation": "cgroup", "cgroup": "/sys/fs/cgroup/system.slice/x/jobs"}}
                """);
        switch (ClusterConfig.readWorker(file)) {
            case Result.Ok<ClusterConfig.Worker, String> result -> {
                assertEquals("w1", result.value().peer().name());
                assertEquals(
                        Path.of("/sys/fs/cgroup/system.slice/x/jobs"),
                        MustCast.mustCast(
                                        ClusterJobContainerCgroup.class,
                                        result.value().jobs())
                                .containerParent());
            }
            case Result.Err<ClusterConfig.Worker, String> result -> throw new AssertionError(result.error());
        }
        Files.writeString(file, """
                {"control": {"host": "control.example", "port": 7301, "fingerprint": "cc"}, "keys": "./keys",
                 "name": "w1", "jobs": {"isolation": "process"}}
                """);
        switch (ClusterConfig.readWorker(file)) {
            case Result.Ok<ClusterConfig.Worker, String> result ->
                assertEquals(ClusterJobContainerProcess.INSTANCE, result.value().jobs());
            case Result.Err<ClusterConfig.Worker, String> result -> throw new AssertionError(result.error());
        }
        Files.writeString(file, """
                {"control": {"host": "control.example", "port": 7301, "fingerprint": "cc"}, "keys": "./keys",
                 "name": "w1", "jobs": {"isolation": "docker"}}
                """);
        assertTrue(ClusterConfig.readWorker(file).resultIsErr());
    }
}
