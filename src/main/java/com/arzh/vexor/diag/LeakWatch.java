package com.arzh.vexor.diag;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Diagnostics-only leak watching. Tracks named gauges over time and
 * weakly-held objects; watching never keeps an object alive, so the
 * diagnostic cannot leak what it watches. Gate off = no sampling.
 */
public final class LeakWatch {
    /** Sustained-growth detector over a ring of samples. */
    public static final class GrowthTracker {
        private final double[] ring;
        private int head, count;
        private final double slopeThresholdPerSample;

        /** Threshold derived: growth of more than 1 unit/sample sustained
         *  across the whole window is flagged; flat/noisy series are not. */
        public GrowthTracker(int windowSamples) { this(windowSamples, 1.0); }

        public GrowthTracker(int windowSamples, double slopeThresholdPerSample) {
            if (windowSamples < 4) throw new IllegalArgumentException("window must be >= 4");
            this.ring = new double[windowSamples];
            this.slopeThresholdPerSample = slopeThresholdPerSample;
        }

        public void sample(double value) {
            ring[head] = value;
            head = (head + 1) % ring.length;
            if (count < ring.length) count++;
        }

        /** Least-squares slope per sample; 0 until window is full. */
        public double slope() {
            if (count < ring.length) return 0;
            int n = ring.length;
            double meanX = (n - 1) / 2.0, meanY = 0;
            for (int i = 0; i < n; i++) meanY += at(i);
            meanY /= n;
            double num = 0, den = 0;
            for (int i = 0; i < n; i++) {
                double dx = i - meanX;
                num += dx * (at(i) - meanY);
                den += dx * dx;
            }
            return den == 0 ? 0 : num / den;
        }

        private double at(int i) { return ring[(head + i) % ring.length]; }
        public boolean growing() { return count >= ring.length && slope() > slopeThresholdPerSample; }
        public int samples() { return count; }
    }

    public record WatchReport(List<String> growingGauges, int watchedAlive, int watchedCollected) {
        public String render() {
            StringBuilder sb = new StringBuilder("LeakWatch report\n");
            sb.append("watched objects: ").append(watchedAlive).append(" alive, ")
              .append(watchedCollected).append(" collected\n");
            if (growingGauges.isEmpty()) sb.append("growing gauges: none\n");
            else for (String g : growingGauges) sb.append("GROWING: ").append(g).append('\n');
            return sb.toString();
        }
    }

    private final Map<String, GrowthTracker> gauges = new HashMap<>();
    private final List<WeakReference<Object>> watched = new ArrayList<>();
    private final int windowSamples;
    private boolean enabled = true;
    private long samplesTaken;

    /** Window 64 samples: at one sample/second that is about a minute of
     *  history, long enough to separate a leak slope from load spikes. */
    public LeakWatch() { this(64); }
    public LeakWatch(int windowSamples) { this.windowSamples = windowSamples; }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public void sampleGauge(String name, double value) {
        if (!enabled) return;
        gauges.computeIfAbsent(Objects.requireNonNull(name), n -> new GrowthTracker(windowSamples)).sample(value);
        samplesTaken++;
    }

    public void watch(Object object) {
        if (!enabled) return;
        watched.add(new WeakReference<>(Objects.requireNonNull(object)));
    }

    public WatchReport report() {
        List<String> growing = new ArrayList<>();
        for (Map.Entry<String, GrowthTracker> e : gauges.entrySet())
            if (e.getValue().growing()) growing.add(e.getKey() + " slope=" + e.getValue().slope());
        int alive = 0;
        for (WeakReference<Object> ref : watched) if (ref.get() != null) alive++;
        return new WatchReport(List.copyOf(growing), alive, watched.size() - alive);
    }

    public long samplesTaken() { return samplesTaken; }
    public int gaugeCount() { return gauges.size(); }
}
