package compilerxyz.main.eval.builtin;

import compilerxyz.main.eval.dynamic.DynPanic;
import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.ProcessSpawn;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;

@BuiltinFull(uniqueId = 6616L, lift = false)
public final class ExecNix {
    private final TMap<String, String> realized = new TMap<>();
    private final Path rootsDir;

    public ExecNix(Path rootsDir) {
        this.rootsDir = rootsDir;
    }

    private static String nixString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("${", "\\${") + "\"";
    }

    public synchronized String execNixPath(ExecNixpkgs nixpkgs) {
        var key = nixpkgs.execNixpkgsKey();
        var memo = realized.getOpt(key);
        if (memo.optIsSome()) return memo.optUnwrap();
        String hash;
        try {
            hash = HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
        var link = rootsDir.resolve(hash);
        if (Files.isSymbolicLink(link) && Files.isDirectory(link)) {
            String store;
            try {
                store = Files.readSymbolicLink(link).toString();
            } catch (IOException e) {
                throw new DynPanic("exec: cannot read the nix root " + link + ": " + e.getMessage());
            }
            var path = store + "/bin";
            realized.put(key, path);
            return path;
        }
        var expression = new StringBuilder("let pkgs = import (builtins.fetchTarball { url = ")
                .append(nixString(nixpkgs.url()))
                .append("; sha256 = ")
                .append(nixString(nixpkgs.sha256()))
                .append("; }) {}; in pkgs.buildEnv { name = \"allig-exec-pin\"; ignoreCollisions = true; paths = [");
        for (var name : nixpkgs.packages()) {
            expression.append(" pkgs");
            for (var segment : name.split("\\.")) expression.append('.').append(nixString(segment));
        }
        expression.append(" ]; }");
        try {
            Files.createDirectories(link.getParent());
        } catch (IOException e) {
            throw new DynPanic(
                    "exec: cannot create the nix roots directory " + link.getParent() + ": " + e.getMessage());
        }
        var builder = new ProcessBuilder("nix-build", "-o", link.toString(), "-E", expression.toString())
                .redirectInput(ProcessBuilder.Redirect.from(Path.of("/dev/null").toFile()));
        Process process;
        byte[] stdout;
        byte[] stderr;
        int status;
        try {
            process = ProcessSpawn.spawnStart(builder);
            var outFuture = new CompletableFuture<byte[]>();
            var errFuture = new CompletableFuture<byte[]>();
            Thread.ofVirtual().start(() -> {
                try {
                    outFuture.complete(process.getInputStream().readAllBytes());
                } catch (IOException e) {
                    outFuture.complete(new byte[0]);
                }
            });
            Thread.ofVirtual().start(() -> {
                try {
                    errFuture.complete(process.getErrorStream().readAllBytes());
                } catch (IOException e) {
                    errFuture.complete(new byte[0]);
                }
            });
            status = process.waitFor();
            stdout = outFuture.join();
            stderr = errFuture.join();
        } catch (IOException e) {
            throw new DynPanic("exec: cannot run nix-build: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DynPanic("exec: interrupted while realizing nixpkgs packages");
        }
        if (status != 0) {
            throw new DynPanic("exec: nix-build of " + nixpkgs.packages() + " from " + nixpkgs.url()
                    + " failed with status " + status + ":\n" + new String(stderr, StandardCharsets.UTF_8));
        }
        var out = new String(stdout, StandardCharsets.UTF_8).strip();
        if (out.isEmpty() || out.contains("\n")) {
            throw new DynPanic("exec: nix-build printed " + (out.isEmpty() ? "no store path" : "several store paths")
                    + " for the pinned environment");
        }
        var path = out + "/bin";
        realized.put(key, path);
        return path;
    }
}
