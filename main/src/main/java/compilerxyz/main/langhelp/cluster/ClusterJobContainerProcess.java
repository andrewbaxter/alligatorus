package compilerxyz.main.langhelp.cluster;

import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

public final class ClusterJobContainerProcess implements ClusterJobContainer {
    public static final ClusterJobContainerProcess INSTANCE = new ClusterJobContainerProcess();
    private static final int EXIT_OUT_OF_MEMORY = 3;
    private static final long SAMPLE_MS = 500;
    private static final long TICKS_PER_SECOND = 100;

    private ClusterJobContainerProcess() {}

    private static long residentKb(long pid) {
        try {
            for (var line : Files.readAllLines(Path.of("/proc/" + pid + "/status"))) {
                if (line.startsWith("VmRSS:")) {
                    return Long.parseLong(
                            line.substring("VmRSS:".length()).trim().split("\\s+")[0]);
                }
            }
        } catch (IOException | NumberFormatException e) {
            return 0;
        }
        return 0;
    }

    @Override
    public ClusterJobContained clusterJobContainerPrepare(long job, long memoryMb, long cores) {
        var peakKb = new AtomicLong();
        var cpuTicks = new AtomicLong();
        var root = new AtomicLong();
        var sampler = new Thread(
                () -> {
                    while (true) {
                        var pid = root.get();
                        if (pid != 0) {
                            var handle = ProcessHandle.of(pid);
                            if (handle.isEmpty() || !handle.get().isAlive()) return;
                            var resident = residentKb(pid);
                            for (var child : handle.get().descendants().toList()) {
                                resident += residentKb(child.pid());
                            }
                            peakKb.accumulateAndGet(resident, Math::max);
                            try {
                                var stat = Files.readString(Path.of("/proc/" + pid + "/stat"));
                                var fields = stat.substring(stat.lastIndexOf(')') + 2)
                                        .split(" ");
                                var ticks = Long.parseLong(fields[11])
                                        + Long.parseLong(fields[12])
                                        + Long.parseLong(fields[13])
                                        + Long.parseLong(fields[14]);
                                cpuTicks.accumulateAndGet(ticks, Math::max);
                            } catch (IOException | NumberFormatException | IndexOutOfBoundsException e) {
                            }
                        }
                        try {
                            Thread.sleep(SAMPLE_MS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                },
                "job-" + job + "-sampler");
        sampler.setDaemon(true);
        sampler.start();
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
                root.set(pid);
            }

            @Override
            public Usage clusterJobContainedUsage() {
                return new Usage(peakKb.get() / 1024, cpuTicks.get() * 1000 / TICKS_PER_SECOND);
            }

            @Override
            public boolean clusterJobContainedOutOfMemory(int exitStatus) {
                return exitStatus == EXIT_OUT_OF_MEMORY;
            }

            @Override
            public void clusterJobContainedClose() {
                sampler.interrupt();
                ProcessHandle.of(root.get()).ifPresent(handle -> {
                    for (var child : handle.descendants().toList()) child.destroyForcibly();
                    handle.destroyForcibly();
                });
            }
        };
    }
}
