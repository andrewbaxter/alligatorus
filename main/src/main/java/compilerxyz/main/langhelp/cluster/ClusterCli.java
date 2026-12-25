package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestDiskKey;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseDiskKey;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseFailedData;
import compilerxyz.main.cluster.RoleWorker;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.LocalFilesDisk;
import compilerxyz.main.langhelp.RootCompiler;
import compilerxyz.main.langhelp.RootCompilerLocal;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.CountDownLatch;

public final class ClusterCli {
    public static final String USAGE = """
                   alligatorus keygen <dir>
                   alligatorus control <config.json>
                   alligatorus worker <config.json>
                   alligatorus worker-diskkey <config.json> <out-file>
                   alligatorus flash <device> --image <image.raw> [--init --role worker|control [--name <name>]
                                   [--control <host:port> --control-key <fingerprint>]
                                   [--member <fingerprint>=<role>=<name>]... [--force]]
                   alligatorus meta-read <partition> <dir>""";
    private static final long WORKER_REDIAL_MS = 5000;

    public ClusterCli() {}

    public static RootCompiler cliRootCompiler(Opt<Path> cluster, ImportCredentials importCredentials) {
        if (cluster.optIsNone()) {
            return new RootCompilerLocal(new CacheReal(CacheReal.cacheDirDefault()), importCredentials);
        }
        ClusterConfig.Peer config;
        switch (ClusterConfig.readPeer(cluster.optUnwrap())) {
            case Result.Ok<ClusterConfig.Peer, String> result -> config = result.value();
            case Result.Err<ClusterConfig.Peer, String> result -> {
                System.err.println("error: " + result.error());
                System.exit(2);
                throw new IllegalStateException("unreachable");
            }
        }
        ClusterKeys keys;
        switch (ClusterKeys.read(config.keys())) {
            case Result.Ok<ClusterKeys, String> result -> keys = result.value();
            case Result.Err<ClusterKeys, String> result -> {
                System.err.println("error: " + result.error());
                System.exit(2);
                throw new IllegalStateException("unreachable");
            }
        }
        return switch (ClusterClient.connect(
                keys,
                config.host(),
                config.port(),
                config.fingerprint(),
                config.name(),
                LocalFilesDisk.INSTANCE,
                System.err::println)) {
            case Result.Ok<ClusterClient, String> result -> new RootCompilerCluster(result.value(), importCredentials);
            case Result.Err<ClusterClient, String> result -> {
                System.err.println("error: " + result.error());
                System.exit(2);
                throw new IllegalStateException("unreachable");
            }
        };
    }

    private static Result<ClusterKeys, String> keysOf(Path dir) {
        return ClusterKeys.read(dir);
    }

    public int cliRun(String command, String path, String[] rest) {
        return switch (command) {
            case "control" -> control(Path.of(path));
            case "worker" -> worker(Path.of(path));
            case "worker-diskkey" -> {
                if (rest.length != 1) {
                    System.err.println(USAGE);
                    yield 2;
                }
                yield workerDiskKey(Path.of(path), Path.of(rest[0]));
            }
            case "flash" -> flash(Path.of(path), rest);
            case "meta-read" -> {
                if (rest.length != 1) {
                    System.err.println(USAGE);
                    yield 2;
                }
                yield switch (ClusterFlash.metaExtract(Path.of(path), Path.of(rest[0]))) {
                    case Result.Ok<ClusterFlash.Meta, String> result -> {
                        System.err.println("meta-read: " + result.value().role() + " node "
                                + result.value().fingerprint());
                        yield 0;
                    }
                    case Result.Err<ClusterFlash.Meta, String> result -> {
                        System.err.println("meta-read: " + result.error());
                        yield 1;
                    }
                };
            }
            case "keygen" -> {
                var keys = ClusterKeys.generate("alligatorus");
                try {
                    keys.clusterKeysWrite(Path.of(path));
                } catch (IOException e) {
                    System.err.println("keygen: cannot write " + path + ": " + e.getMessage());
                    yield 2;
                }
                System.out.println(keys.clusterKeysFingerprint());
                yield 0;
            }
            default -> throw new IllegalArgumentException("not a cluster command: " + command);
        };
    }

    int control(Path configFile) {
        ClusterConfig.Control config;
        switch (ClusterConfig.readControl(configFile)) {
            case Result.Ok<ClusterConfig.Control, String> result -> config = result.value();
            case Result.Err<ClusterConfig.Control, String> result -> {
                System.err.println("control: " + result.error());
                return 2;
            }
        }
        ClusterKeys keys;
        switch (keysOf(config.keys())) {
            case Result.Ok<ClusterKeys, String> result -> keys = result.value();
            case Result.Err<ClusterKeys, String> result -> {
                System.err.println("control: " + result.error());
                return 2;
            }
        }
        try (var cache = new CacheReal(config.cache());
                var control = new ClusterControl(
                        cache,
                        config.diskKeys(),
                        keys,
                        config.members(),
                        config.host(),
                        config.port(),
                        ClusterEstimate.Options.DEFAULT)) {
            System.err.println("control: listening on " + config.host() + ":" + control.controlPort() + " as "
                    + keys.clusterKeysFingerprint());
            new CountDownLatch(1).await();
            return 0;
        } catch (IOException e) {
            System.err.println(
                    "control: cannot listen on " + config.host() + ":" + config.port() + ": " + e.getMessage());
            return 2;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        }
    }

    int worker(Path configFile) {
        ClusterConfig.Worker config;
        switch (ClusterConfig.readWorker(configFile)) {
            case Result.Ok<ClusterConfig.Worker, String> result -> config = result.value();
            case Result.Err<ClusterConfig.Worker, String> result -> {
                System.err.println("worker: " + result.error());
                return 2;
            }
        }
        ClusterKeys keys;
        switch (keysOf(config.peer().keys())) {
            case Result.Ok<ClusterKeys, String> result -> keys = result.value();
            case Result.Err<ClusterKeys, String> result -> {
                System.err.println("worker: " + result.error());
                return 2;
            }
        }
        var peer = config.peer();
        while (true) {
            switch (ClusterWorker.connect(
                    keys, peer.host(), peer.port(), peer.fingerprint(), peer.name(), config.jobs())) {
                case Result.Ok<ClusterWorker, String> result -> {
                    System.err.println("worker: connected to " + peer.host() + ":" + peer.port());
                    result.value().workerAwaitClosed();
                    System.err.println("worker: the control node connection closed");
                }
                case Result.Err<ClusterWorker, String> result -> System.err.println("worker: " + result.error());
            }
            try {
                Thread.sleep(WORKER_REDIAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 0;
            }
        }
    }

    int workerDiskKey(Path configFile, Path out) {
        ClusterConfig.Peer config;
        switch (ClusterConfig.readPeer(configFile)) {
            case Result.Ok<ClusterConfig.Peer, String> result -> config = result.value();
            case Result.Err<ClusterConfig.Peer, String> result -> {
                System.err.println("worker-diskkey: " + result.error());
                return 2;
            }
        }
        ClusterKeys keys;
        switch (keysOf(config.keys())) {
            case Result.Ok<ClusterKeys, String> result -> keys = result.value();
            case Result.Err<ClusterKeys, String> result -> {
                System.err.println("worker-diskkey: " + result.error());
                return 2;
            }
        }
        var accepted = new TSet<String>();
        accepted.add(config.fingerprint());
        var handler = new ClusterHandler() {
            @Override
            public Response clusterHandlerRequest(Request request) {
                return new ResponseFailed(new ResponseFailedData("not a request a worker answers"));
            }

            @Override
            public void clusterHandlerEvent(Event event) {}

            @Override
            public void clusterHandlerClosed() {}
        };
        ClusterConn conn;
        switch (ClusterConn.dial(
                new ClusterTls(keys, accepted),
                config.host(),
                config.port(),
                new RoleWorker(),
                config.name(),
                handler)) {
            case Result.Err<ClusterConn, String> result -> {
                System.err.println("worker-diskkey: " + result.error());
                return 1;
            }
            case Result.Ok<ClusterConn, String> result -> conn = result.value();
        }
        try (conn) {
            switch (conn.connRequest(new RequestDiskKey())) {
                case ResponseDiskKey response -> {
                    var parent = out.toAbsolutePath().getParent();
                    if (parent != null) Files.createDirectories(parent);
                    var partial = out.resolveSibling(out.getFileName() + ".partial");
                    Files.writeString(partial, response.value().key());
                    Files.setPosixFilePermissions(partial, PosixFilePermissions.fromString("rw-------"));
                    Files.move(partial, out, StandardCopyOption.ATOMIC_MOVE);
                    System.err.println("worker-diskkey: wrote the disk key to " + out);
                    return 0;
                }
                case ResponseFailed response -> {
                    System.err.println("worker-diskkey: " + response.value().message());
                    return 1;
                }
                default -> throw new IllegalStateException("unexpected answer to disk_key");
            }
        } catch (ClusterDisconnected e) {
            System.err.println("worker-diskkey: the control node connection ended: " + e.getMessage());
            return 1;
        } catch (IOException e) {
            System.err.println("worker-diskkey: cannot write " + out + ": " + e.getMessage());
            return 1;
        }
    }

    int flash(Path device, String[] rest) {
        Opt<Path> image = Opt.none();
        Opt<String> role = Opt.none();
        Opt<String> name = Opt.none();
        Opt<String> controlHost = Opt.none();
        var controlPort = ClusterFlash.CONTROL_PORT;
        Opt<String> controlKey = Opt.none();
        var members = new TList<ClusterFlash.Member>();
        var init = false;
        var force = false;
        var usable = true;
        for (int i = 0; i < rest.length && usable; i++) {
            switch (rest[i]) {
                case "--init" -> init = true;
                case "--force" -> force = true;
                default -> {
                    if (i + 1 >= rest.length) {
                        usable = false;
                        break;
                    }
                    var value = rest[++i];
                    switch (rest[i - 1]) {
                        case "--image" -> image = Opt.some(Path.of(value));
                        case "--role" -> role = Opt.some(value);
                        case "--name" -> name = Opt.some(value);
                        case "--control-key" -> controlKey = Opt.some(value);
                        case "--control" -> {
                            var colon = value.lastIndexOf(':');
                            if (colon < 0) {
                                usable = false;
                                break;
                            }
                            controlHost = Opt.some(value.substring(0, colon));
                            try {
                                controlPort = Integer.parseInt(value.substring(colon + 1));
                            } catch (NumberFormatException e) {
                                usable = false;
                            }
                        }
                        case "--member" -> {
                            var parts = value.split("=", 3);
                            if (parts.length != 3) {
                                usable = false;
                                break;
                            }
                            members.add(new ClusterFlash.Member(parts[0], parts[1], parts[2]));
                        }
                        default -> usable = false;
                    }
                }
            }
        }
        Opt<ClusterFlash.Identity> identity = Opt.none();
        if (init) {
            identity = switch (role.optUnwrapOr("")) {
                case "worker" -> {
                    if (controlHost.optIsNone() || controlKey.optIsNone()) {
                        usable = false;
                        yield Opt.none();
                    }
                    yield Opt.some(new ClusterFlash.Identity.Worker(
                            controlHost.optUnwrap(), controlPort, controlKey.optUnwrap(), name.optUnwrapOr("worker")));
                }
                case "control" -> Opt.some(new ClusterFlash.Identity.Control(members));
                default -> {
                    usable = false;
                    yield Opt.none();
                }
            };
        }
        if (!usable || image.optIsNone()) {
            System.err.println(USAGE);
            return 2;
        }
        return switch (new ClusterFlash().flash(device, image.optUnwrap(), identity, force)) {
            case Result.Ok<String, String> result -> {
                System.out.println(result.value());
                yield 0;
            }
            case Result.Err<String, String> result -> {
                System.err.println("flash: " + result.error());
                yield 1;
            }
        };
    }
}
