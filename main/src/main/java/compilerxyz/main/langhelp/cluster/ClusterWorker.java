package compilerxyz.main.langhelp.cluster;

import com.sun.management.OperatingSystemMXBean;
import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.EventJobLog;
import compilerxyz.main.cluster.EventJobLogData;
import compilerxyz.main.cluster.JobOutcome;
import compilerxyz.main.cluster.JobOutcomeFailed;
import compilerxyz.main.cluster.JobOutcomeFailedData;
import compilerxyz.main.cluster.JobOutcomeOom;
import compilerxyz.main.cluster.JobOutcomeOomData;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestCapacity;
import compilerxyz.main.cluster.RequestCapacityData;
import compilerxyz.main.cluster.RequestJobCancel;
import compilerxyz.main.cluster.RequestJobDone;
import compilerxyz.main.cluster.RequestJobDoneData;
import compilerxyz.main.cluster.RequestJobResult;
import compilerxyz.main.cluster.RequestJobRun;
import compilerxyz.main.cluster.RequestJobRunData;
import compilerxyz.main.cluster.RequestWorkerStatus;
import compilerxyz.main.cluster.RequestWorkerStatusData;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseFailedData;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.cluster.RoleWorker;
import compilerxyz.main.cluster.UsageData;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.ProcessSpawn;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class ClusterWorker implements AutoCloseable {
    private static final long MB = 1024 * 1024;
    private static final long STATUS_PERIOD_MS = 2000;
    private final CountDownLatch closed = new CountDownLatch(1);
    private final CompletableFuture<ClusterConn> control = new CompletableFuture<>();
    private final TMap<Long, Running> running = new TMap<>();
    private final AtomicLong attempts = new AtomicLong();
    private final ClusterJobContainer container;

    private static final class Running {
        final long attempt;
        final ClusterJobContainer.ClusterJobContained contained;
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        Running(long attempt, ClusterJobContainer.ClusterJobContained contained) {
            this.attempt = attempt;
            this.contained = contained;
        }
    }

    private ClusterWorker(ClusterJobContainer container) {
        this.container = container;
    }

    public static Result<ClusterWorker, String> connect(
            ClusterKeys keys,
            String host,
            int port,
            String controlFingerprint,
            String name,
            ClusterJobContainer container) {
        var accepted = new TSet<String>();
        accepted.add(controlFingerprint);
        var worker = new ClusterWorker(container);
        var handler = new ClusterHandler() {
            @Override
            public Response clusterHandlerRequest(Request request) {
                return switch (request) {
                    case RequestJobRun requestVariant -> {
                        Thread.ofVirtual().start(() -> worker.runJob(requestVariant.value()));
                        yield new ResponseOk();
                    }
                    case RequestJobCancel requestVariant -> {
                        Opt<Running> found;
                        synchronized (worker.running) {
                            found = worker.running.getOpt(requestVariant.value().job());
                        }
                        if (found.optIsSome()) {
                            found.optUnwrap().cancelled.set(true);
                            found.optUnwrap().contained.clusterJobContainedClose();
                        }
                        yield new ResponseOk();
                    }
                    default -> new ResponseFailed(new ResponseFailedData("not a request a worker answers"));
                };
            }

            @Override
            public void clusterHandlerEvent(Event event) {}

            @Override
            public void clusterHandlerClosed() {
                var orphans = new TList<Running>();
                synchronized (worker.running) {
                    for (var entry : worker.running.entrySet()) orphans.add(entry.getValue());
                }
                for (var orphan : orphans) {
                    orphan.cancelled.set(true);
                    orphan.contained.clusterJobContainedClose();
                }
                worker.closed.countDown();
            }
        };
        var dialed = ClusterConn.dial(new ClusterTls(keys, accepted), host, port, new RoleWorker(), name, handler);
        ClusterConn conn;
        switch (dialed) {
            case Result.Err<ClusterConn, String> result -> {
                return Result.err(result.error());
            }
            case Result.Ok<ClusterConn, String> result -> conn = result.value();
        }
        worker.control.complete(conn);
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        var answer = conn.connRequest(new RequestCapacity(
                new RequestCapacityData(Runtime.getRuntime().availableProcessors(), os.getTotalMemorySize() / MB)));
        switch (answer) {
            case ResponseOk response -> {}
            default -> {
                worker.close();
                return Result.err("the control node did not accept the worker capacity: " + answer);
            }
        }
        var status = new Thread(
                () -> {
                    while (!conn.connIsClosed()) {
                        try {
                            conn.connRequest(new RequestWorkerStatus(new RequestWorkerStatusData(
                                    pressurePermille(Path.of("/proc/pressure/cpu"), "some"),
                                    memoryAvailableMb(Path.of("/proc/meminfo")),
                                    pressurePermille(Path.of("/proc/pressure/memory"), "full"))));
                        } catch (ClusterDisconnected e) {
                            return;
                        }
                        try {
                            Thread.sleep(STATUS_PERIOD_MS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                },
                "worker-status");
        status.setDaemon(true);
        status.start();
        return Result.ok(worker);
    }

    public static long memoryAvailableMb(Path meminfo) {
        try {
            for (var line : Files.readAllLines(meminfo)) {
                if (line.startsWith("MemAvailable:")) {
                    return Long.parseLong(line.substring("MemAvailable:".length())
                                    .trim()
                                    .split("\\s+")[0])
                            / 1024;
                }
            }
        } catch (IOException | NumberFormatException e) {
            throw new IllegalStateException("reading " + meminfo, e);
        }
        throw new IllegalStateException(meminfo + " has no MemAvailable line");
    }

    public static long pressurePermille(Path file, String kind) {
        try {
            for (var line : Files.readAllLines(file)) {
                if (!line.startsWith(kind + " ")) continue;
                for (var field : line.split("\\s+")) {
                    if (field.startsWith("avg10=")) {
                        return Math.round(Double.parseDouble(field.substring("avg10=".length())) * 10);
                    }
                }
            }
        } catch (IOException | NumberFormatException e) {
            throw new IllegalStateException("reading the pressure stall information " + file, e);
        }
        throw new IllegalStateException(file + " has no " + kind + " line");
    }

    private ClusterConn control() {
        return control.join();
    }

    public void workerAwaitClosed() {
        try {
            closed.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public int workerRunningJobs() {
        synchronized (running) {
            return running.size();
        }
    }

    private static void deleteTree(Path root) {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            for (var p : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        } catch (IOException e) {
            System.err.println("worker: cannot delete the job directory " + root + ": " + e.getMessage());
        }
    }

    private void jobDone(RequestJobRunData job, JobOutcome outcome, UsageData usage) {
        try {
            control().connRequest(new RequestJobDone(new RequestJobDoneData(job.job(), outcome, usage)));
        } catch (ClusterDisconnected e) {
            System.err.println("worker: job " + job.job() + " ended but the control node is gone: " + e.getMessage());
        }
    }

    private static UsageData usage(ClusterJobContainer.ClusterJobContained contained, long startedNanos) {
        var measured = contained.clusterJobContainedUsage();
        return new UsageData(measured.cpuMs(), measured.peakMb(), (System.nanoTime() - startedNanos) / 1_000_000);
    }

    void runJob(RequestJobRunData job) {
        var control = control();
        var startedNanos = System.nanoTime();
        var java = ProcessHandle.current()
                .info()
                .command()
                .orElseThrow(() -> new IllegalStateException("the platform reports no java executable"));
        Path jobTmp;
        try {
            jobTmp = Files.createTempDirectory(
                    Path.of(System.getProperty("java.io.tmpdir")), "allig-job-" + job.job() + "-");
        } catch (IOException e) {
            jobDone(
                    job,
                    new JobOutcomeFailed(new JobOutcomeFailedData("cannot create a job directory: " + e.getMessage())),
                    new UsageData(0, 0, 0));
            return;
        }
        ClusterJobContainer.ClusterJobContained contained;
        try {
            contained = container.clusterJobContainerPrepare(job.job(), job.memoryMb(), job.cores());
        } catch (IOException e) {
            deleteTree(jobTmp);
            jobDone(
                    job,
                    new JobOutcomeFailed(new JobOutcomeFailedData("cannot prepare the job: " + e.getMessage())),
                    new UsageData(0, 0, 0));
            return;
        }
        var argv = new TList<String>();
        argv.add(java);
        var modular = false;
        for (var argument : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
            if (argument.startsWith("-Xmx")
                    || argument.startsWith("-Xms")
                    || argument.startsWith("-XX:")
                    || argument.startsWith("-Djava.io.tmpdir=")) continue;
            if (argument.equals("--module-path") || argument.equals("-p") || argument.startsWith("--module-path=")) {
                modular = true;
            }
            argv.add(argument);
        }
        argv.addAll(contained.clusterJobContainedJvmOptions());
        argv.add("-Djava.io.tmpdir=" + jobTmp);
        argv.add("-cp");
        argv.add(System.getProperty("java.class.path"));
        if (modular) {
            argv.add("-m");
            argv.add("compilerxyz.main/compilerxyz.main.langhelp.Main");
        } else {
            argv.add("compilerxyz.main.langhelp.Main");
        }
        argv.add("worker-job");
        var command = new ArrayList<String>();
        for (var part : contained.clusterJobContainedCommand(argv)) command.add(part);
        var builder = new ProcessBuilder(command);
        builder.environment().put("TMPDIR", jobTmp.toString());
        Process process;
        try {
            process = ProcessSpawn.spawnStart(builder);
        } catch (IOException e) {
            contained.clusterJobContainedClose();
            deleteTree(jobTmp);
            jobDone(
                    job,
                    new JobOutcomeFailed(new JobOutcomeFailedData("cannot start a job process: " + e.getMessage())),
                    new UsageData(0, 0, 0));
            return;
        }
        contained.clusterJobContainedStarted(process.pid());
        var entry = new Running(attempts.incrementAndGet(), contained);
        synchronized (running) {
            running.put(job.job(), entry);
        }
        var doneSent = new AtomicBoolean(false);
        var child = ClusterConn.overStreams(
                "job-" + job.job(), process.getInputStream(), process.getOutputStream(), process.getOutputStream());
        child.connStart(new ClusterHandler() {
            @Override
            public Response clusterHandlerRequest(Request request) {
                return switch (request) {
                    case RequestJobResult requestVariant -> {
                        doneSent.set(true);
                        yield control.connRequest(new RequestJobDone(new RequestJobDoneData(
                                requestVariant.value().job(),
                                requestVariant.value().outcome(),
                                usage(contained, startedNanos))));
                    }
                    default -> control.connRequest(request);
                };
            }

            @Override
            public void clusterHandlerEvent(Event event) {
                control.connEvent(event);
            }

            @Override
            public void clusterHandlerClosed() {}
        });
        var stderr = new Thread(
                () -> {
                    try (var reader = new BufferedReader(
                            new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            control.connEvent(new EventJobLog(new EventJobLogData(job.job(), line)));
                        }
                    } catch (IOException | ClusterDisconnected e) {
                        System.err.println("worker: job " + job.job() + " log relay ended: " + e.getMessage());
                    }
                },
                "job-" + job.job() + "-stderr");
        stderr.setDaemon(true);
        stderr.start();
        var timedOut = new AtomicBoolean(false);
        Thread.ofVirtual().start(() -> {
            try {
                if (!process.waitFor(job.deadlineMs(), TimeUnit.MILLISECONDS)) {
                    timedOut.set(true);
                    contained.clusterJobContainedClose();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            child.connRequest(new RequestJobRun(job));
        } catch (ClusterDisconnected e) {
            System.err.println("worker: job " + job.job() + " process ended early: " + e.getMessage());
        }
        child.close();
        try {
            if (doneSent.get()) {
                contained.clusterJobContainedClose();
                process.waitFor();
                stderr.join();
                return;
            }
            var status = process.waitFor();
            stderr.join();
            var usage = usage(contained, startedNanos);
            JobOutcome outcome;
            if (entry.cancelled.get()) {
                outcome = new JobOutcomeFailed(new JobOutcomeFailedData("cancelled by the control node"));
            } else if (timedOut.get()) {
                outcome = new JobOutcomeFailed(new JobOutcomeFailedData(
                        "exceeded the deadline of " + job.deadlineMs() + " ms and was killed"));
            } else if (contained.clusterJobContainedOutOfMemory(status)) {
                outcome = new JobOutcomeOom(new JobOutcomeOomData(job.memoryMb()));
            } else {
                outcome = new JobOutcomeFailed(
                        new JobOutcomeFailedData("the job process exited with status " + status + " before reporting"));
            }
            contained.clusterJobContainedClose();
            jobDone(job, outcome, usage);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            contained.clusterJobContainedClose();
        } finally {
            synchronized (running) {
                var current = running.getOpt(job.job());
                if (current.optIsSome() && current.optUnwrap().attempt == entry.attempt) running.remove(job.job());
            }
            deleteTree(jobTmp);
        }
    }

    @Override
    public void close() {
        control().close();
    }
}
