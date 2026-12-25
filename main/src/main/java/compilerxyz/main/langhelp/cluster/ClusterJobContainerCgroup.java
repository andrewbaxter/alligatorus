package compilerxyz.main.langhelp.cluster;

import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ClusterJobContainerCgroup implements ClusterJobContainer {
    private static final int EXIT_OUT_OF_MEMORY = 3;
    private static final long CPU_PERIOD_US = 100_000;
    private static final long MB = 1024 * 1024;
    private static final long KILL_POLL_MS = 50;
    private final Path parent;

    public ClusterJobContainerCgroup(Path parent) {
        this.parent = parent;
    }

    public Path containerParent() {
        return parent;
    }

    private static long statField(Path file, String name) {
        try {
            for (var line : Files.readAllLines(file)) {
                if (line.startsWith(name + " "))
                    return Long.parseLong(line.substring(name.length() + 1).strip());
            }
        } catch (IOException | NumberFormatException e) {
            throw new IllegalStateException("reading the cgroup statistics " + file, e);
        }
        throw new IllegalStateException(file + " has no " + name + " line");
    }

    @Override
    public ClusterJobContained clusterJobContainerPrepare(long job, long memoryMb, long cores) throws IOException {
        var dir = parent.resolve("job-" + job);
        Files.createDirectory(dir);
        Files.writeString(dir.resolve("memory.max"), Long.toString(memoryMb * MB));
        Files.writeString(dir.resolve("memory.oom.group"), "1");
        Files.writeString(dir.resolve("cpu.max"), cores * CPU_PERIOD_US + " " + CPU_PERIOD_US);
        return new ClusterJobContained() {
            @Override
            public TList<String> clusterJobContainedJvmOptions() {
                return TList.of(
                        "-Xmx" + memoryMb * 3 / 4 + "m",
                        "-XX:+ExitOnOutOfMemoryError",
                        "-XX:ActiveProcessorCount=" + cores);
            }

            @Override
            public TList<String> clusterJobContainedCommand(TList<String> argv) {
                return argv;
            }

            @Override
            public void clusterJobContainedStarted(long pid) {
                try {
                    Files.writeString(dir.resolve("cgroup.procs"), Long.toString(pid));
                } catch (IOException e) {
                    throw new IllegalStateException("placing process " + pid + " into the job cgroup " + dir, e);
                }
            }

            @Override
            public Usage clusterJobContainedUsage() {
                try {
                    return new Usage(
                            Long.parseLong(Files.readString(dir.resolve("memory.peak"))
                                            .strip())
                                    / MB,
                            statField(dir.resolve("cpu.stat"), "usage_usec") / 1000);
                } catch (IOException | NumberFormatException e) {
                    throw new IllegalStateException("reading the cgroup peak memory of " + dir, e);
                }
            }

            @Override
            public boolean clusterJobContainedOutOfMemory(int exitStatus) {
                return exitStatus == EXIT_OUT_OF_MEMORY || statField(dir.resolve("memory.events"), "oom_kill") > 0;
            }

            @Override
            public void clusterJobContainedClose() {
                try {
                    Files.writeString(dir.resolve("cgroup.kill"), "1");
                    while (statField(dir.resolve("cgroup.events"), "populated") != 0) {
                        Thread.sleep(KILL_POLL_MS);
                    }
                    Files.delete(dir);
                } catch (IOException e) {
                    throw new IllegalStateException("removing the job cgroup " + dir, e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
    }
}
