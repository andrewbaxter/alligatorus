package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.cluster.JobOutcomeOk;
import compilerxyz.main.cluster.JobOutcomeOom;
import compilerxyz.main.cluster.JobOutcomeOomData;
import compilerxyz.main.cluster.RequestJobDoneData;
import compilerxyz.main.cluster.RequestJobRunData;
import compilerxyz.main.cluster.RequestWorkerStatusData;
import compilerxyz.main.cluster.UsageData;
import compilerxyz.main.eval.CompileConfigRegistry;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.eval.SourceId;
import compilerxyz.main.langhelp.cache.CacheClient;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cluster.ClusterEstimate;
import compilerxyz.main.langhelp.cluster.ClusterScheduler;
import compilerxyz.main.langhelp.cluster.ClusterWorker;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0301ClusterSchedulerTest {
    private static final ClusterEstimate.Options OPTIONS = new ClusterEstimate.Options(64, 60_000, 200);

    private static final class FakeWorker implements ClusterScheduler.Worker {
        final TList<RequestJobRunData> runs = new TList<>();
        final TList<Long> cancels = new TList<>();

        @Override
        public void workerRun(RequestJobRunData run) {
            runs.add(run);
        }

        @Override
        public void workerCancel(long job) {
            cancels.add(job);
        }
    }

    private static RequestWorkerStatusData calm(long availableMb) {
        return new RequestWorkerStatusData(0, availableMb, 0);
    }

    private static ClusterScheduler.Build start(ClusterScheduler scheduler, CacheReal cache, long source) {
        return scheduler.schedulerBuildStart(
                "dev",
                cache.cacheSession(CacheClient.local()),
                Helpers.emptyImportCredentials(),
                new CompileId(CompileConfigRegistry.ROOT, new SourceId(source)),
                "local:/m" + source + ".at");
    }

    @Test
    public void test03010UnseenJobTakesAWholeIdleWorker(@TempDir Path tmp) throws Exception {
        try (var cache = new CacheReal(tmp)) {
            var scheduler = new ClusterScheduler(cache, OPTIONS);
            var small = new FakeWorker();
            var big = new FakeWorker();
            scheduler.schedulerWorkerCapacity("s", small, 4, 8_000);
            scheduler.schedulerWorkerCapacity("b", big, 8, 32_000);
            var build = start(scheduler, cache, 1);
            assertEquals(1, big.runs.size(), "no history anywhere: the largest idle worker, whole");
            assertEquals(0, small.runs.size());
            assertEquals(24_000, big.runs.get(0).memoryMb(), "three quarters of the worker's memory");
            assertEquals(8, big.runs.get(0).cores());
            start(scheduler, cache, 2);
            assertEquals(1, small.runs.size());
            assertEquals(6_000, small.runs.get(0).memoryMb());
            start(scheduler, cache, 3);
            assertEquals(1, scheduler.schedulerQueuedJobs());
            scheduler.schedulerJobDone(
                    "b",
                    new RequestJobDoneData(big.runs.get(0).job(), new JobOutcomeOk(), new UsageData(500, 300, 1000)));
            assertEquals(Opt.none(), build.done.get(1, TimeUnit.SECONDS));
            assertEquals(1, cache.resourcesSamples("local:/m1.at").size(), "a successful run is a sample");
            assertEquals(0, scheduler.schedulerQueuedJobs());
            assertEquals(2, big.runs.size());
            assertEquals(345, big.runs.get(1).memoryMb(), "the fleet's 300 MB plus the margin");
        }
    }

    @Test
    public void test03011PlacementRespectsReportedMemoryAndPressure(@TempDir Path tmp) throws Exception {
        try (var cache = new CacheReal(tmp)) {
            var scheduler = new ClusterScheduler(cache, OPTIONS);
            var worker = new FakeWorker();
            cache.resourcesRecord("local:/m1.at", new CacheReal.ResourceSample(2_000, 10, 10, "ok"));
            scheduler.schedulerWorkerCapacity("w", worker, 4, 16_000);
            scheduler.schedulerWorkerStatus("w", new RequestWorkerStatusData(0, 16_000, 500));
            start(scheduler, cache, 1);
            assertEquals(0, worker.runs.size(), "a worker under memory pressure takes nothing");
            scheduler.schedulerWorkerStatus("w", calm(1_000));
            assertEquals(0, worker.runs.size(), "a 2.3 GB grant does not fit 1 GB of reported headroom");
            scheduler.schedulerWorkerStatus("w", calm(12_000));
            assertEquals(1, worker.runs.size());
            assertEquals(2_300, worker.runs.get(0).memoryMb());
        }
    }

    @Test
    public void test03012OomGrowsThenTakesAWholeWorkerThenFails(@TempDir Path tmp) throws Exception {
        try (var cache = new CacheReal(tmp)) {
            var scheduler = new ClusterScheduler(cache, OPTIONS);
            var worker = new FakeWorker();
            cache.resourcesRecord("local:/m1.at", new CacheReal.ResourceSample(1_000, 10, 10, "ok"));
            scheduler.schedulerWorkerCapacity("w", worker, 4, 4_000);
            var build = start(scheduler, cache, 1);
            assertEquals(1_150, worker.runs.get(0).memoryMb());
            scheduler.schedulerJobDone(
                    "w",
                    new RequestJobDoneData(
                            worker.runs.get(0).job(),
                            new JobOutcomeOom(new JobOutcomeOomData(1_150)),
                            new UsageData(10, 1_150, 10)));
            assertEquals(2, worker.runs.size(), "retried at once with twice the memory");
            assertEquals(2_300, worker.runs.get(1).memoryMb());
            scheduler.schedulerJobDone(
                    "w",
                    new RequestJobDoneData(
                            worker.runs.get(1).job(),
                            new JobOutcomeOom(new JobOutcomeOomData(2_300)),
                            new UsageData(10, 2_300, 10)));
            assertEquals(3, worker.runs.size(), "twice again exceeds the ceiling: the whole worker");
            assertEquals(3_000, worker.runs.get(2).memoryMb());
            scheduler.schedulerJobDone(
                    "w",
                    new RequestJobDoneData(
                            worker.runs.get(2).job(),
                            new JobOutcomeOom(new JobOutcomeOomData(3_000)),
                            new UsageData(10, 3_000, 10)));
            var failure = build.done.get(1, TimeUnit.SECONDS);
            assertTrue(failure.optIsSome() && failure.optUnwrap().contains("no worker has more"), failure.toString());
            assertEquals(3, cache.resourcesSamples("local:/m1.at").size() - 1, "every OOM is a sample");
        }
    }

    @Test
    public void test03013ClientLossCancelsRunningJobs(@TempDir Path tmp) throws Exception {
        try (var cache = new CacheReal(tmp)) {
            var scheduler = new ClusterScheduler(cache, OPTIONS);
            var worker = new FakeWorker();
            cache.resourcesRecord("local:/m1.at", new CacheReal.ResourceSample(100, 10, 10, "ok"));
            scheduler.schedulerWorkerCapacity("w", worker, 4, 4_000);
            var build = start(scheduler, cache, 1);
            assertEquals(1, worker.runs.size());
            scheduler.schedulerClientLeft("dev");
            assertEquals(TList.of(worker.runs.get(0).job()).toString(), worker.cancels.toString());
            assertTrue(build.done.get(1, TimeUnit.SECONDS).optIsSome());
        }
    }

    @Test
    public void test03014WorkerMetricsParse(@TempDir Path tmp) throws Exception {
        var meminfo = tmp.resolve("meminfo");
        Files.writeString(
                meminfo, "MemTotal:       65536000 kB\nMemFree:         1024000 kB\nMemAvailable:   20480000 kB\n");
        assertEquals(20_000, ClusterWorker.memoryAvailableMb(meminfo));
        var pressure = tmp.resolve("memory");
        Files.writeString(
                pressure,
                "some avg10=12.50 avg60=3.00 avg300=1.00 total=100\nfull avg10=4.25 avg60=1.00 avg300=0.00 total=50\n");
        assertEquals(125, ClusterWorker.pressurePermille(pressure, "some"));
        assertEquals(43, ClusterWorker.pressurePermille(pressure, "full"), "rounded to permille");
    }
}
