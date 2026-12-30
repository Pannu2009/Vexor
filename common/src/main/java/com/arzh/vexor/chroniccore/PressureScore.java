package com.arzh.vexor.chroniccore;

/**
 * Turns a {@link MetricsSnapshot} into one explainable pressure score,
 * 0 (idle) to 100 (crash imminent).
 *
 * <p>Weighted mostly by old-gen occupancy (the true live set) and GC
 * overhead (the lag predictor), with allocation rate and meshing queue
 * as leading indicators. Each signal contributes through a ramp: zero
 * below its calm point, full weight at its danger point, linear between.
 * Unknown signals are dropped and the remaining weights renormalised,
 * so missing host data never inflates or deflates the score.
 */
public final class PressureScore {

    // Weights sum to 100 when every signal is known.
    static final double W_OLD_GEN = 35.0;
    static final double W_HEAP = 20.0;
    static final double W_GC = 20.0;
    static final double W_ALLOC = 10.0;
    static final double W_QUEUE = 8.0;
    static final double W_FRAME = 7.0;

    private PressureScore() {
    }

    /**
     * Per-signal breakdown so a log line can explain the score.
     * Sub-scores are 0..1, or NaN when the signal was unknown.
     */
    public record Breakdown(
            int score,
            double oldGen,
            double heap,
            double gc,
            double alloc,
            double queue,
            double frame) {

        public String describe() {
            return "score=" + score
                    + " [oldgen=" + part(oldGen)
                    + " heap=" + part(heap)
                    + " gc=" + part(gc)
                    + " alloc=" + part(alloc)
                    + " queue=" + part(queue)
                    + " frame=" + part(frame) + "]";
        }

        private static String part(double v) {
            return Double.isNaN(v) ? "?" : String.valueOf(Math.round(v * 100.0));
        }
    }

    public static int compute(MetricsSnapshot s) {
        return breakdown(s).score();
    }

    public static Breakdown breakdown(MetricsSnapshot s) {
        double oldGen = ramp(s.oldGenRatio(), 0.55, 0.95);
        double heap = ramp(s.heapRatio(), 0.60, 0.97);
        double gc = ramp(s.gcOverheadRatio(), 0.02, 0.25);
        double alloc = s.hasAllocRate()
                ? ramp(s.allocRateBytesPerSec() / 1_048_576.0, 20.0, 200.0)
                : Double.NaN;
        double queue = s.hasQueueDepth()
                ? ramp(s.meshingQueueDepth(), 50.0, 500.0)
                : Double.NaN;
        double frame = s.hasFrameP95()
                ? ramp(s.frameP95Ms(), 33.0, 100.0)
                : Double.NaN;

        double weighted = 0.0;
        double weights = 0.0;
        double[][] parts = {
                {oldGen, W_OLD_GEN}, {heap, W_HEAP}, {gc, W_GC},
                {alloc, W_ALLOC}, {queue, W_QUEUE}, {frame, W_FRAME}};
        for (double[] part : parts) {
            if (!Double.isNaN(part[0])) {
                weighted += part[0] * part[1];
                weights += part[1];
            }
        }
        int score = weights == 0.0
                ? 0
                : PressureState.clampScore((int) Math.round(weighted / weights * 100.0));
        return new Breakdown(score, oldGen, heap, gc, alloc, queue, frame);
    }

    /** 0 at/below {@code calm}, 1 at/above {@code danger}, linear between. */
    static double ramp(double value, double calm, double danger) {
        if (Double.isNaN(value)) {
            return Double.NaN;
        }
        if (value <= calm) {
            return 0.0;
        }
        if (value >= danger) {
            return 1.0;
        }
        return (value - calm) / (danger - calm);
    }
}
