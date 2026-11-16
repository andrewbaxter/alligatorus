package compilerxyz.main.eval.builtin;

import compilerxyz.prelude.annotations.BuiltinFull;
import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

@BuiltinFull(uniqueId = 6554L, lift = false)
public final class ExecSandboxes {
    private final TList<Path> roots = new TList<>();

    public ExecSandboxes() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            synchronized (this) {
                for (var root : roots) {
                    if (!Files.exists(root)) continue;
                    try (var walk = Files.walk(root)) {
                        for (var p : walk.sorted(Comparator.reverseOrder()).toList()) {
                            Files.deleteIfExists(p);
                        }
                    } catch (IOException e) {
                        throw new IllegalStateException("exec: cannot delete sandbox directory " + root, e);
                    }
                }
            }
        }));
    }

    synchronized void register(Path root) {
        roots.add(root);
    }
}
