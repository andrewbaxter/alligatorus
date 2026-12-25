package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.Role;
import compilerxyz.main.cluster.RoleClient;
import compilerxyz.main.cluster.RoleWorker;
import compilerxyz.main.safejson.Json;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ClusterConfig {
    private ClusterConfig() {}

    public record Control(
            String host, int port, Path keys, Path cache, Path diskKeys, TMap<String, ClusterServer.Member> members) {}

    public record Peer(String host, int port, String fingerprint, Path keys, String name) {}

    public record Worker(Peer peer, ClusterJobContainer jobs) {}

    private static Path pathField(JsonValue object, Json.FieldPath at, String name, Path base) {
        return base.resolve(JsonValues.string(
                        JsonValues.object(object, at).getOpt(name).optUnwrap(), at.field(name)))
                .normalize();
    }

    public static Result<Control, String> readControl(Path file) {
        try {
            var parent = file.toAbsolutePath().getParent();
            if (parent == null) throw new IllegalArgumentException("the config file has no directory");
            var base = parent;
            var at = Json.FieldPath.root();
            var root = JsonValues.parse(Files.readString(file));
            var object = JsonValues.object(root, at);
            var listen = object.getOpt("listen").optUnwrap();
            var host = JsonValues.string(
                    JsonValues.object(listen, at.field("listen")).getOpt("host").optUnwrap(), at.field("listen"));
            var port = (int) JsonValues.numberInt(
                    JsonValues.object(listen, at.field("listen")).getOpt("port").optUnwrap(), at.field("listen"));
            var members = new TMap<String, ClusterServer.Member>();
            var membersAt = at.field("members");
            for (var member : JsonValues.array(object.getOpt("members").optUnwrap(), membersAt)) {
                var fields = JsonValues.object(member, membersAt);
                var fingerprint = JsonValues.string(fields.getOpt("fingerprint").optUnwrap(), membersAt);
                var roleName = JsonValues.string(fields.getOpt("role").optUnwrap(), membersAt);
                Role role = switch (roleName) {
                    case "worker" -> new RoleWorker();
                    case "client" -> new RoleClient();
                    default -> throw new IllegalArgumentException("member role must be worker or client: " + roleName);
                };
                var name = JsonValues.string(fields.getOpt("name").optUnwrap(), membersAt);
                if (members.getOpt(fingerprint).optIsSome()) {
                    throw new IllegalArgumentException("member registered twice: " + fingerprint);
                }
                members.put(fingerprint, new ClusterServer.Member(role, name));
            }
            return Result.ok(new Control(
                    host,
                    port,
                    pathField(root, at, "keys", base),
                    pathField(root, at, "cache", base),
                    pathField(root, at, "disk_keys", base),
                    members));
        } catch (IOException | RuntimeException e) {
            return Result.err("cannot read the control config " + file + ": " + e.getMessage());
        }
    }

    private static Peer peer(JsonValue root, Path base) {
        var at = Json.FieldPath.root();
        var object = JsonValues.object(root, at);
        var control = JsonValues.object(object.getOpt("control").optUnwrap(), at.field("control"));
        var controlAt = at.field("control");
        return new Peer(
                JsonValues.string(control.getOpt("host").optUnwrap(), controlAt),
                (int) JsonValues.numberInt(control.getOpt("port").optUnwrap(), controlAt),
                JsonValues.string(control.getOpt("fingerprint").optUnwrap(), controlAt),
                pathField(root, at, "keys", base),
                JsonValues.string(object.getOpt("name").optUnwrap(), at.field("name")));
    }

    public static Result<Peer, String> readPeer(Path file) {
        try {
            var parent = file.toAbsolutePath().getParent();
            if (parent == null) throw new IllegalArgumentException("the config file has no directory");
            return Result.ok(peer(JsonValues.parse(Files.readString(file)), parent));
        } catch (IOException | RuntimeException e) {
            return Result.err("cannot read the cluster config " + file + ": " + e.getMessage());
        }
    }

    public static Result<Worker, String> readWorker(Path file) {
        try {
            var parent = file.toAbsolutePath().getParent();
            if (parent == null) throw new IllegalArgumentException("the config file has no directory");
            var root = JsonValues.parse(Files.readString(file));
            var at = Json.FieldPath.root();
            var jobsAt = at.field("jobs");
            var jobs =
                    JsonValues.object(JsonValues.object(root, at).getOpt("jobs").optUnwrap(), jobsAt);
            var isolation = JsonValues.string(jobs.getOpt("isolation").optUnwrap(), jobsAt);
            ClusterJobContainer container = switch (isolation) {
                case "cgroup" ->
                    new ClusterJobContainerCgroup(
                            Path.of(JsonValues.string(jobs.getOpt("cgroup").optUnwrap(), jobsAt.field("cgroup"))));
                case "process" -> ClusterJobContainerProcess.INSTANCE;
                default -> throw new IllegalArgumentException("jobs.isolation must be cgroup or process: " + isolation);
            };
            return Result.ok(new Worker(peer(root, parent), container));
        } catch (IOException | RuntimeException e) {
            return Result.err("cannot read the worker config " + file + ": " + e.getMessage());
        }
    }
}
