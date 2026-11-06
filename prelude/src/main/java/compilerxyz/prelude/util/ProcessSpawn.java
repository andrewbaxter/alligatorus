package compilerxyz.prelude.util;

import java.io.IOException;

public final class ProcessSpawn {
    public static final ProcessSpawn LOCK = new ProcessSpawn();

    private ProcessSpawn() {}

    public static Process spawnStart(ProcessBuilder builder) throws IOException {
        synchronized (LOCK) {
            return builder.start();
        }
    }
}
