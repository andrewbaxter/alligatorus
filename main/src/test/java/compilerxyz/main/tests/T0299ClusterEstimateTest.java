package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.main.langhelp.cluster.ClusterEstimate;
import compilerxyz.prelude.util.TList;
import org.junit.jupiter.api.Test;

public final class T0299ClusterEstimateTest {
    private static final ClusterEstimate.Options OPTIONS = new ClusterEstimate.Options(100, 1000, 200);
    private static final long LARGEST = 100_000;

    private static CacheReal.ResourceSample ok(long peakMb) {
        return new CacheReal.ResourceSample(peakMb, 1000, 1000, "ok");
    }

    @Test
    public void test02990Grants() {
        var none = new TList<CacheReal.ResourceSample>();
        assertEquals(
                new ClusterEstimate.Grant.WholeWorker(),
                ClusterEstimate.grant(none, none, LARGEST, OPTIONS),
                "unseen with no fleet history: a whole worker");
        assertEquals(
                new ClusterEstimate.Grant.Sized(100, 1),
                ClusterEstimate.grant(TList.of(ok(10)), none, LARGEST, OPTIONS),
                "never below the minimum");
        assertEquals(
                new ClusterEstimate.Grant.Sized(230, 1),
                ClusterEstimate.grant(none, TList.of(ok(100), ok(200), ok(150), ok(120)), LARGEST, OPTIONS),
                "unseen with a fleet: the fleet's weighted 90th percentile plus the margin");
        assertEquals(
                new ClusterEstimate.Grant.Sized(460, 1),
                ClusterEstimate.grant(TList.of(ok(200), ok(400)), none, LARGEST, OPTIONS),
                "own samples beat the fleet");
        assertEquals(
                new ClusterEstimate.Grant.WholeWorker(),
                ClusterEstimate.grant(TList.of(ok(LARGEST)), none, LARGEST, OPTIONS),
                "a grant no worker offers is tried on a whole worker");
    }

    @Test
    public void test02991RecencyAndOom() {
        var cheaper = new TList<CacheReal.ResourceSample>();
        for (int i = 0; i < 12; i++) cheaper.add(ok(900));
        for (int i = 0; i < 24; i++) cheaper.add(ok(100));
        assertEquals(
                new ClusterEstimate.Grant.Sized(115, 1),
                ClusterEstimate.grant(cheaper, new TList<>(), LARGEST, OPTIONS),
                "a module that got cheaper is granted less");
        var oom = TList.of(ok(200), new CacheReal.ResourceSample(512, 100, 100, "oom"));
        assertEquals(
                new ClusterEstimate.Grant.Sized(1178, 1),
                ClusterEstimate.grant(oom, new TList<>(), LARGEST, OPTIONS),
                "an OOM at L counts as a peak of 2L");
        assertEquals(
                new ClusterEstimate.Grant.Sized(1024, 2),
                ClusterEstimate.afterOom(512, 2, LARGEST),
                "the retry after an OOM doubles");
        assertEquals(
                new ClusterEstimate.Grant.WholeWorker(),
                ClusterEstimate.afterOom(LARGEST, 2, LARGEST),
                "a retry no worker fits is a whole worker");
    }

    @Test
    public void test02992Cores() {
        var parallel = TList.of(
                new CacheReal.ResourceSample(100, 3500, 1000, "ok"),
                new CacheReal.ResourceSample(100, 2000, 1000, "ok"));
        assertEquals(
                new ClusterEstimate.Grant.Sized(115, 4),
                ClusterEstimate.grant(parallel, new TList<>(), LARGEST, OPTIONS),
                "cores: the ceiling of the weighted 90th percentile of cpu over wall");
    }
}
