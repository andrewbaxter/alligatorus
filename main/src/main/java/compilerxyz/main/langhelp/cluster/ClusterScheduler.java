package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.CompileGot;
import compilerxyz.main.cluster.CompileGotCached;
import compilerxyz.main.cluster.CompileGotCachedData;
import compilerxyz.main.cluster.CompileGotCompute;
import compilerxyz.main.cluster.CompileGotWait;
import compilerxyz.main.cluster.JobOutcomeFailed;
import compilerxyz.main.cluster.JobOutcomeOk;
import compilerxyz.main.cluster.JobOutcomeOom;
import compilerxyz.main.cluster.JobOutcomeParked;
import compilerxyz.main.cluster.RequestJobDoneData;
import compilerxyz.main.cluster.RequestJobRunData;
import compilerxyz.main.cluster.RequestWorkerStatusData;
import compilerxyz.main.eval.CompileId;
import compilerxyz.main.langhelp.ImportCredentials;
import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cache.CacheSession;
import compilerxyz.main.langhelp.cache.CompileProductCodec;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.util.concurrent.CompletableFuture;

public final class ClusterScheduler {
    private static final int FLEET_SAMPLES = 64;

    public interface Worker {
        void workerRun(RequestJobRunData run);

        void workerCancel(long job);
    }

    public static final class Build {
        public final long id;
        public final String client;
        public final CacheSession session;
        public final ImportCredentials credentials;
        public final CompileId root;
        public final CompletableFuture<Opt<String>> done = new CompletableFuture<>();
        boolean finished;
        int inFlight;

        Build(long id, String client, CacheSession session, ImportCredentials credentials, CompileId root) {
            this.id = id;
            this.client = client;
            this.session = session;
            this.credentials = credentials;
            this.root = root;
        }
    }

    public static final class Job {
        public final long id;
        public final Build build;
        public final CompileId compile;
        public final String specKey;
        long memoryMb;
        long cores;
        boolean wholeWorker;
        boolean sizedByOom;

        Opt<WorkerState> worker = Opt.none();
        Opt<CompileId> waitingFor = Opt.none();
        final TList<CompileId> claimsHeld = new TList<>();
        boolean queued;

        Job(long id, Build build, CompileId compile, String specKey) {
            this.id = id;
            this.build = build;
            this.compile = compile;
            this.specKey = specKey;
        }
    }

    private static final class WorkerState {
        final String key;
        final Worker handle;
        long memoryMb;
        long cores;
        long memoryAvailableMb;
        long memoryPressurePermille;
        long cpuPressurePermille;
        final TMap<Long, Job> running = new TMap<>();

        WorkerState(String key, Worker handle) {
            this.key = key;
            this.handle = handle;
        }

        long ceilingMb() {
            return memoryMb * 3 / 4;
        }
    }

    private final CacheReal cache;
    private final ClusterEstimate.Options options;
    private final CompileProductCodec codec = new CompileProductCodec();
    private final Object lock = new Object();
    private final TMap<String, WorkerState> workers = new TMap<>();
    private final TMap<Long, Job> jobs = new TMap<>();
    private final TMap<CompileId, Job> claims = new TMap<>();
    private final TMap<CompileId, TList<Job>> waiters = new TMap<>();
    private final TList<Job> queue = new TList<>();
    private long nextJob = 1;
    private long nextBuild = 1;
    private long parked;

    public ClusterScheduler(CacheReal cache, ClusterEstimate.Options options) {
        this.cache = cache;
        this.options = options;
    }

    public int schedulerRunningJobs() {
        synchronized (lock) {
            var count = 0;
            for (var entry : workers.entrySet())
                count += entry.getValue().running.size();
            return count;
        }
    }

    public int schedulerQueuedJobs() {
        synchronized (lock) {
            return queue.size();
        }
    }

    public long schedulerParkedJobs() {
        synchronized (lock) {
            return parked;
        }
    }

    public void schedulerWorkerCapacity(String key, Worker handle, long cores, long memoryMb) {
        synchronized (lock) {
            var worker = workers.computeIfAbsentT(key, k -> new WorkerState(key, handle));
            worker.cores = cores;
            worker.memoryMb = memoryMb;
            worker.memoryAvailableMb = memoryMb;
            schedule();
        }
    }

    public void schedulerWorkerStatus(String key, RequestWorkerStatusData status) {
        synchronized (lock) {
            var worker = workers.getOpt(key);
            if (worker.optIsNone()) return;
            worker.optUnwrap().memoryAvailableMb = status.memoryAvailableMb();
            worker.optUnwrap().memoryPressurePermille = status.memoryPressurePermille();
            worker.optUnwrap().cpuPressurePermille = status.cpuPressurePermille();
            schedule();
        }
    }

    public void schedulerWorkerLeft(String key) {
        synchronized (lock) {
            var worker = workers.getOpt(key);
            if (worker.optIsNone()) return;
            workers.remove(key);
            var running = new TList<Job>();
            for (var entry : worker.optUnwrap().running.entrySet()) running.add(entry.getValue());
            for (var job : running) {
                job.worker = Opt.none();
                releaseClaims(job);
                requeue(job);
            }
            schedule();
        }
    }

    public void schedulerJobDispatchLost(String workerKey, long jobId) {
        synchronized (lock) {
            var job = jobs.getOpt(jobId);
            if (job.optIsNone()) return;
            detach(job.optUnwrap(), workerKey);
            requeue(job.optUnwrap());
            schedule();
        }
    }

    public void schedulerJobRefused(String workerKey, long jobId, String message) {
        synchronized (lock) {
            var job = jobs.getOpt(jobId);
            if (job.optIsNone()) return;
            detach(job.optUnwrap(), workerKey);
            finish(job.optUnwrap().build, Opt.some(message));
        }
    }

    private static void detach(Job job, String workerKey) {
        if (job.worker.optIsSome() && job.worker.optUnwrap().key.equals(workerKey)) {
            job.worker.optUnwrap().running.remove(job.id);
            job.worker = Opt.none();
        }
    }

    public Build schedulerBuildStart(
            String client, CacheSession session, ImportCredentials credentials, CompileId root, String specKey) {
        synchronized (lock) {
            var build = new Build(nextBuild++, client, session, credentials, root);
            var job = new Job(nextJob++, build, root, specKey);
            jobs.put(job.id, job);
            claim(job, root);
            requeue(job);
            schedule();
            return build;
        }
    }

    public void schedulerBuildSettle(Build build) throws InterruptedException {
        synchronized (lock) {
            while (build.inFlight > 0) lock.wait();
            var finished = new TList<Long>();
            for (var entry : jobs.entrySet()) {
                if (entry.getValue().build.id == build.id) finished.add(entry.getKey());
            }
            for (var id : finished) jobs.remove(id);
        }
    }

    public Result<Job, String> schedulerJobAcquire(long id, String workerKey) {
        synchronized (lock) {
            var job = jobs.getOpt(id);
            if (job.optIsNone()) return Result.err("unknown job " + id);
            var worker = job.optUnwrap().worker;
            if (worker.optIsNone() || !worker.optUnwrap().key.equals(workerKey)) {
                return Result.err("job " + id + " is not running on this worker");
            }
            if (job.optUnwrap().build.finished) return Result.err("the build of job " + id + " has finished");
            job.optUnwrap().build.inFlight++;
            return Result.ok(job.optUnwrap());
        }
    }

    public void schedulerJobRelease(Job job) {
        synchronized (lock) {
            job.build.inFlight--;
            lock.notifyAll();
        }
    }

    public Opt<Build> schedulerBuildOfJob(long id) {
        synchronized (lock) {
            return jobs.getOpt(id).optMap(j -> j.build);
        }
    }

    public void schedulerClientLeft(String client) {
        synchronized (lock) {
            var cancelled = new TList<Build>();
            for (var entry : jobs.entrySet()) {
                var build = entry.getValue().build;
                if (build.client.equals(client) && !build.finished && !cancelled.contains(build)) {
                    cancelled.add(build);
                }
            }
            for (var build : cancelled) finish(build, Opt.some("the client disconnected"));
        }
    }

    public void schedulerJobDone(String workerKey, RequestJobDoneData data) {
        synchronized (lock) {
            var reporting = workers.getOpt(workerKey);
            if (reporting.optIsSome()) reporting.optUnwrap().running.remove(data.job());
            var found = jobs.getOpt(data.job());
            if (found.optIsNone()) {
                schedule();
                return;
            }
            var job = found.optUnwrap();
            if (job.worker.optIsSome()) {
                job.worker.optUnwrap().running.remove(job.id);
                job.worker = Opt.none();
            }
            System.err.println("control: job " + job.id + " " + job.specKey + " done: " + data.outcome() + " usage "
                    + data.usage());
            releaseClaims(job);
            switch (data.outcome()) {
                case JobOutcomeOk outcome -> {
                    cache.resourcesRecord(
                            job.specKey,
                            new CacheReal.ResourceSample(
                                    data.usage().peakMb(),
                                    data.usage().cpuMs(),
                                    data.usage().wallMs(),
                                    "ok"));
                    if (job.compile.equals(job.build.root)) finish(job.build, Opt.none());
                }
                case JobOutcomeParked outcome -> {
                    parked++;
                    var waiting = ClusterCodec.compileIdIn(outcome.value().waiting());
                    if (cache.compilesLookup(job.build.session, waiting).optIsSome()
                            || claims.getOpt(waiting).optIsNone()) {
                        requeue(job);
                    } else {
                        job.waitingFor = Opt.some(waiting);
                        var list = waiters.computeIfAbsentT(waiting, k -> new TList<>());
                        if (!list.contains(job)) list.add(job);
                    }
                }
                case JobOutcomeFailed outcome ->
                    finish(job.build, Opt.some(outcome.value().message()));
                case JobOutcomeOom outcome -> {
                    var limit = outcome.value().limitMb();
                    cache.resourcesRecord(
                            job.specKey,
                            new CacheReal.ResourceSample(
                                    limit, data.usage().cpuMs(), data.usage().wallMs(), "oom"));
                    if (job.wholeWorker) {
                        finish(
                                job.build,
                                Opt.some("out of memory compiling " + job.specKey + " with " + limit
                                        + " MB, a whole worker; no worker has more"));
                    } else {
                        job.sizedByOom = true;
                        switch (ClusterEstimate.afterOom(limit, job.cores, largestCeilingMb())) {
                            case ClusterEstimate.Grant.Sized grant -> {
                                job.memoryMb = grant.memoryMb();
                                job.cores = grant.cores();
                            }
                            case ClusterEstimate.Grant.WholeWorker grant -> job.wholeWorker = true;
                        }
                        requeue(job);
                    }
                }
            }
            schedule();
        }
    }

    public CompileGot schedulerCompileGet(Job job, CompileId id) {
        var present = cache.compilesLookup(job.build.session, id);
        if (present.optIsSome()) {
            return new CompileGotCached(new CompileGotCachedData(
                    ClusterJson.toNode(codec.compileProductCodecResToValue(present.optUnwrap()))));
        }
        synchronized (lock) {
            var owner = claims.getOpt(id);
            if (owner.optIsNone()) {
                claim(job, id);
                return new CompileGotCompute();
            }
            if (owner.optUnwrap().id == job.id) return new CompileGotCompute();
            if (owner.optUnwrap().queued) {
                var ahead = owner.optUnwrap();
                for (int i = 0; i < queue.size(); i++) {
                    if (queue.get(i).id == ahead.id) {
                        queue.removeAt(i);
                        break;
                    }
                }
                ahead.queued = false;
                releaseClaims(ahead);
                claim(job, id);
                return new CompileGotCompute();
            }
            var at = owner.optUnwrap();
            var seen = new TSet<Long>();
            while (true) {
                if (at.id == job.id) {
                    claim(job, id);
                    return new CompileGotCompute();
                }
                if (!seen.add(at.id) || at.waitingFor.optIsNone()) break;
                var next = claims.getOpt(at.waitingFor.optUnwrap());
                if (next.optIsNone()) break;
                at = next.optUnwrap();
            }
            job.waitingFor = Opt.some(id);
            var list = waiters.computeIfAbsentT(id, k -> new TList<>());
            if (!list.contains(job)) list.add(job);
            return new CompileGotWait();
        }
    }

    public void schedulerCompilePut(Job job, CompileId id) {
        synchronized (lock) {
            var owner = claims.getOpt(id);
            if (owner.optIsSome() && owner.optUnwrap().id == job.id) claims.remove(id);
            wake(id);
            schedule();
        }
    }

    public void schedulerHint(Job job, CompileId compile, String specKey) {
        if (cache.compilesLookup(job.build.session, compile).optIsSome()) return;
        synchronized (lock) {
            if (claims.getOpt(compile).optIsSome() || job.build.finished) return;
            var ahead = new Job(nextJob++, job.build, compile, specKey);
            jobs.put(ahead.id, ahead);
            claim(ahead, compile);
            requeue(ahead);
            schedule();
        }
    }

    private void claim(Job job, CompileId id) {
        claims.put(id, job);
        if (!job.claimsHeld.contains(id)) job.claimsHeld.add(id);
    }

    private void releaseClaims(Job job) {
        for (var id : job.claimsHeld) {
            var owner = claims.getOpt(id);
            if (owner.optIsSome() && owner.optUnwrap().id == job.id) {
                claims.remove(id);
                wake(id);
            }
        }
        job.claimsHeld.clear();
    }

    private void wake(CompileId id) {
        var waiting = waiters.getOpt(id);
        if (waiting.optIsNone()) return;
        waiters.remove(id);
        for (var job : waiting.optUnwrap()) {
            job.waitingFor = Opt.none();
            if (job.worker.optIsNone()) requeue(job);
        }
    }

    private void requeue(Job job) {
        if (job.queued || job.build.finished) return;
        job.queued = true;
        queue.add(job);
    }

    private void finish(Build build, Opt<String> failure) {
        if (build.finished) return;
        build.finished = true;
        var dropped = new TList<Integer>();
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).build.id == build.id) dropped.add(i);
        }
        for (int i = dropped.size() - 1; i >= 0; i--) queue.removeAt(dropped.get(i)).queued = false;
        for (var entry : jobs.entrySet()) {
            var job = entry.getValue();
            if (job.build.id != build.id) continue;
            releaseClaims(job);
            if (job.waitingFor.optIsSome()) {
                var list = waiters.getOpt(job.waitingFor.optUnwrap());
                if (list.optIsSome()) {
                    var index = list.optUnwrap().indexOf(job);
                    if (index >= 0) list.optUnwrap().removeAt(index);
                    if (list.optUnwrap().isEmpty()) waiters.remove(job.waitingFor.optUnwrap());
                }
                job.waitingFor = Opt.none();
            }
            if (job.worker.optIsSome()) job.worker.optUnwrap().handle.workerCancel(job.id);
        }
        build.done.complete(failure);
    }

    private long largestCeilingMb() {
        long largest = 0;
        for (var entry : workers.entrySet())
            largest = Math.max(largest, entry.getValue().ceilingMb());
        return largest;
    }

    private void schedule() {
        Opt<WorkerState> largest = Opt.none();
        for (var entry : workers.entrySet()) {
            if (largest.optIsNone()
                    || entry.getValue().ceilingMb() > largest.optUnwrap().ceilingMb()) {
                largest = Opt.some(entry.getValue());
            }
        }
        var wholeQueued = false;
        for (var job : queue) {
            if ((job.memoryMb == 0 && !job.wholeWorker) || (job.wholeWorker && !job.sizedByOom)) {
                job.wholeWorker = false;
                switch (ClusterEstimate.grant(
                        cache.resourcesSamples(job.specKey),
                        cache.resourcesFleet(FLEET_SAMPLES),
                        largestCeilingMb(),
                        options)) {
                    case ClusterEstimate.Grant.Sized grant -> {
                        job.memoryMb = grant.memoryMb();
                        job.cores = grant.cores();
                    }
                    case ClusterEstimate.Grant.WholeWorker grant -> job.wholeWorker = true;
                }
            }
            if (job.wholeWorker) wholeQueued = true;
        }
        var index = 0;
        while (index < queue.size()) {
            var job = queue.get(index);
            Opt<WorkerState> chosen = Opt.none();
            long freeBest = 0;
            for (var entry : workers.entrySet()) {
                var worker = entry.getValue();
                if (worker.memoryPressurePermille > options.pressureMaxPermille()
                        || worker.cpuPressurePermille > options.pressureMaxPermille()) continue;
                if (job.wholeWorker) {
                    if (!worker.running.entrySet().isEmpty()) continue;
                    if (chosen.optIsNone()
                            || worker.ceilingMb() > chosen.optUnwrap().ceilingMb()) {
                        chosen = Opt.some(worker);
                    }
                    continue;
                }
                if (wholeQueued && largest.optIsSome() && worker.key.equals(largest.optUnwrap().key)) continue;
                var grantedMb = 0L;
                var grantedCores = 0L;
                for (var running : worker.running.entrySet()) {
                    grantedMb += running.getValue().memoryMb;
                    grantedCores += running.getValue().cores;
                }
                if (worker.cores - grantedCores < job.cores) continue;
                var free = Math.min(worker.ceilingMb() - grantedMb, worker.memoryAvailableMb);
                if (job.memoryMb > free) continue;
                if (chosen.optIsNone() || free > freeBest) {
                    chosen = Opt.some(worker);
                    freeBest = free;
                }
            }
            if (chosen.optIsNone()) {
                index++;
                continue;
            }
            var worker = chosen.optUnwrap();
            if (job.wholeWorker) {
                job.memoryMb = worker.ceilingMb();
                job.cores = worker.cores;
            }
            queue.removeAt(index);
            job.queued = false;
            job.worker = Opt.some(worker);
            worker.running.put(job.id, job);
            worker.handle.workerRun(new RequestJobRunData(
                    ClusterCodec.compileIdOut(job.compile),
                    job.cores,
                    ClusterCodec.credentialsOut(job.build.credentials),
                    options.deadlineMs(),
                    job.id,
                    job.memoryMb,
                    job.specKey));
        }
    }
}
