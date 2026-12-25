package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.JobOutcome;
import compilerxyz.main.cluster.JobOutcomeFailed;
import compilerxyz.main.cluster.JobOutcomeFailedData;
import compilerxyz.main.cluster.JobOutcomeOk;
import compilerxyz.main.cluster.JobOutcomeParked;
import compilerxyz.main.cluster.JobOutcomeParkedData;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestImportHints;
import compilerxyz.main.cluster.RequestImportHintsData;
import compilerxyz.main.cluster.RequestJobResult;
import compilerxyz.main.cluster.RequestJobResultData;
import compilerxyz.main.cluster.RequestJobRun;
import compilerxyz.main.cluster.RequestJobRunData;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseFailedData;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.eval.CompileModule;
import compilerxyz.main.eval.ImportRequest;
import compilerxyz.main.langhelp.GlobalContext;
import compilerxyz.main.langhelp.ParkRequested;
import compilerxyz.main.langhelp.Sources;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;

public final class ClusterWorkerJob {
    public ClusterWorkerJob() {}

    public void workerJobMain() {
        var stdout = System.out;
        System.setOut(System.err);
        var closed = new CountDownLatch(1);
        var conn = ClusterConn.overStreams("supervisor", System.in, stdout, () -> {});
        conn.connStart(new ClusterHandler() {
            @Override
            public Response clusterHandlerRequest(Request request) {
                return switch (request) {
                    case RequestJobRun requestVariant -> {
                        run(conn, requestVariant.value());
                        yield new ResponseOk();
                    }
                    default -> new ResponseFailed(new ResponseFailedData("the job process only runs jobs"));
                };
            }

            @Override
            public void clusterHandlerEvent(Event event) {}

            @Override
            public void clusterHandlerClosed() {
                closed.countDown();
            }
        });
        try {
            closed.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    void run(ClusterConn conn, RequestJobRunData job) {
        var cache = new ClusterJobCache(conn, job.job());
        var gx = GlobalContext.newContext(cache, cache, cache, cache, ClusterCodec.credentialsIn(job.credentials()));
        var spec = SourceSpecAbsolute.sourceSpecAbsoluteParseKey(job.specKey());
        var compileId = ClusterCodec.compileIdIn(job.compile());
        JobOutcome outcome;
        try {
            outcome = switch (gx.sources.sourcesGet(ImportRequest.plain(spec))) {
                case Result.Err<Sources.SourceResolved, String> result ->
                    new JobOutcomeFailed(new JobOutcomeFailedData(result.error()));
                case Result.Ok<Sources.SourceResolved, String> result ->
                    switch (result.value()) {
                        case Sources.SourceResolved.Bundle resolved ->
                            new JobOutcomeFailed(
                                    new JobOutcomeFailedData("the job root is a bundle: " + job.specKey()));
                        case Sources.SourceResolved.Module resolved -> {
                            if (!resolved.id().equals(compileId.source())) {
                                yield new JobOutcomeFailed(new JobOutcomeFailedData("the job root "
                                        + job.specKey() + " resolved to source "
                                        + resolved.id().value()
                                        + ", not " + compileId.source().value()));
                            }
                            switch (spec) {
                                case SourceSpecAbsolute.Local local -> {
                                    var hints = ClusterImportHints.collect(resolved.module(), local);
                                    if (!hints.isEmpty()) {
                                        var hintList = new ArrayList<String>();
                                        for (var hint : hints) hintList.add(hint);
                                        conn.connRequest(new RequestImportHints(
                                                new RequestImportHintsData(job.job(), hintList)));
                                    }
                                }
                                default -> {}
                            }
                            gx.compiles.compilesGetOrCompute(
                                    compileId,
                                    spec,
                                    () -> CompileModule.compileModuleProduct(
                                            gx, compileId.compileConfig(), resolved, new TList<>(), spec));
                            yield new JobOutcomeOk();
                        }
                    };
            };
        } catch (ParkRequested e) {
            outcome =
                    new JobOutcomeParked(new JobOutcomeParkedData(ClusterCodec.compileIdOut(e.parkRequestedWaiting())));
        } catch (ClusterDisconnected e) {
            throw e;
        } catch (RuntimeException e) {
            var trace = new StringWriter();
            e.printStackTrace(new PrintWriter(trace));
            outcome = new JobOutcomeFailed(new JobOutcomeFailedData("the job failed: " + trace));
        }
        var done = conn.connRequest(new RequestJobResult(new RequestJobResultData(job.job(), outcome)));
        switch (done) {
            case ResponseOk response -> {}
            default -> throw new IllegalStateException("unexpected answer to job_result: " + done);
        }
    }
}
