package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.langhelp.cache.CacheReal;
import compilerxyz.prelude.util.TList;

public final class ClusterEstimate {
    private static final double HALF_LIFE_SAMPLES = 8.0;
    private static final double QUANTILE = 0.9;
    private static final double MARGIN = 1.15;
    private static final long OOM_FACTOR = 2;

    private ClusterEstimate() {}

    public record Options(long memoryMinMb, long deadlineMs, long pressureMaxPermille) {
        public static final Options DEFAULT = new Options(512, 4L * 60 * 60 * 1000, 200);
    }

    public sealed interface Grant {
        record Sized(long memoryMb, long cores) implements Grant {}

        record WholeWorker() implements Grant {}
    }

    private record Weighted(double value, double weight) {}

    static double quantile(TList<Weighted> values) {
        var sorted = new TList<Weighted>();
        sorted.addAll(values);
        sorted.sort((a, b) -> Double.compare(a.value(), b.value()));
        var total = 0.0;
        for (var entry : sorted) total += entry.weight();
        var seen = 0.0;
        for (var entry : sorted) {
            seen += entry.weight();
            if (seen >= QUANTILE * total) return entry.value();
        }
        return sorted.get(sorted.size() - 1).value();
    }

    private static double weight(int index, int count) {
        return Math.pow(0.5, (count - 1 - index) / HALF_LIFE_SAMPLES);
    }

    private static TList<Weighted> peaks(TList<CacheReal.ResourceSample> samples) {
        var out = new TList<Weighted>();
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            var value = sample.outcome().equals("oom") ? sample.peakMb() * OOM_FACTOR : sample.peakMb();
            out.add(new Weighted(value, weight(i, samples.size())));
        }
        return out;
    }

    private static TList<Weighted> parallelism(TList<CacheReal.ResourceSample> samples) {
        var out = new TList<Weighted>();
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            if (!sample.outcome().equals("ok")) continue;
            var ratio = sample.wallMs() == 0 ? 1.0 : (double) sample.cpuMs() / sample.wallMs();
            out.add(new Weighted(ratio, weight(i, samples.size())));
        }
        return out;
    }

    public static Grant grant(
            TList<CacheReal.ResourceSample> samples,
            TList<CacheReal.ResourceSample> fleet,
            long largestWorkerMb,
            Options options) {
        var own = peaks(samples);
        var source = own.isEmpty() ? peaks(fleet) : own;
        if (source.isEmpty()) return new Grant.WholeWorker();
        var memory = Math.max(options.memoryMinMb(), (long) Math.ceil(quantile(source) * MARGIN));
        if (memory > largestWorkerMb) return new Grant.WholeWorker();
        var ratios = parallelism(samples);
        var ratioSource = ratios.isEmpty() ? parallelism(fleet) : ratios;
        var cores = ratioSource.isEmpty() ? 1 : Math.max(1, (long) Math.ceil(quantile(ratioSource)));
        return new Grant.Sized(memory, cores);
    }

    public static Grant afterOom(long limitMb, long cores, long largestWorkerMb) {
        var next = limitMb * OOM_FACTOR;
        if (next > largestWorkerMb) return new Grant.WholeWorker();
        return new Grant.Sized(next, cores);
    }
}
