package com.arzh.vexor.chroniccore;

/**
 * One immutable sample of every signal ChronicBrain watches.
 *
 * <p>Signals a host cannot supply use the UNKNOWN sentinels
 * ({@code -1} for counts/rates, {@code NaN}-free {@code -1.0} for frame
 * time) and are excluded from scoring with weights renormalised, so a
 * partial host still gets a sane score instead of a false alarm.
 *
 * @param timestampMs          sample time, monotonic milliseconds
 * @param heapUsedBytes        heap currently used
 * @param heapMaxBytes         effective heap ceiling (budget-aware)
 * @param oldGenUsedBytes      old-generation live set, -1 if unknown
 * @param oldGenMaxBytes       old-generation ceiling, -1 if unknown
 * @param gcTimeDeltaMs        GC milliseconds since the previous sample
 * @param gcCountDelta         GC cycles since the previous sample
 * @param sampleIntervalMs     milliseconds since the previous sample
 * @param allocRateBytesPerSec allocation rate estimate, -1 if unknown
 * @param directBytes          direct/off-heap buffer bytes, -1 if unknown
 * @param frameP95Ms           frame time p95, -1 if the host does not feed it
 * @param meshingQueueDepth    pending meshing jobs, -1 if unknown
 * @param loadedChunks         loaded chunk count, -1 if unknown
 */
public record MetricsSnapshot(
        long timestampMs,
        long heapUsedBytes,
        long heapMaxBytes,
        long oldGenUsedBytes,
        long oldGenMaxBytes,
        long gcTimeDeltaMs,
        long gcCountDelta,
        long sampleIntervalMs,
        double allocRateBytesPerSec,
        long directBytes,
        double frameP95Ms,
        int meshingQueueDepth,
        int loadedChunks) {

    public static final long UNKNOWN_LONG = -1L;
    public static final double UNKNOWN_DOUBLE = -1.0;
    public static final int UNKNOWN_INT = -1;

    public MetricsSnapshot {
        heapUsedBytes = Math.max(0L, heapUsedBytes);
        heapMaxBytes = Math.max(0L, heapMaxBytes);
        if (oldGenUsedBytes < 0 || oldGenMaxBytes <= 0) {
            oldGenUsedBytes = UNKNOWN_LONG;
            oldGenMaxBytes = UNKNOWN_LONG;
        }
        gcTimeDeltaMs = Math.max(0L, gcTimeDeltaMs);
        gcCountDelta = Math.max(0L, gcCountDelta);
        sampleIntervalMs = Math.max(0L, sampleIntervalMs);
        if (Double.isNaN(allocRateBytesPerSec) || allocRateBytesPerSec < 0) {
            allocRateBytesPerSec = UNKNOWN_DOUBLE;
        }
        if (Double.isNaN(frameP95Ms) || frameP95Ms < 0) {
            frameP95Ms = UNKNOWN_DOUBLE;
        }
        if (meshingQueueDepth < 0) {
            meshingQueueDepth = UNKNOWN_INT;
        }
        if (loadedChunks < 0) {
            loadedChunks = UNKNOWN_INT;
        }
    }

    /** Heap occupancy 0..1+, or NaN when the ceiling is unknown. */
    public double heapRatio() {
        return heapMaxBytes > 0 ? (double) heapUsedBytes / heapMaxBytes : Double.NaN;
    }

    /** Old-gen occupancy 0..1+, or NaN when unknown. */
    public double oldGenRatio() {
        return oldGenMaxBytes > 0
                ? (double) oldGenUsedBytes / oldGenMaxBytes
                : Double.NaN;
    }

    /** Fraction of the sample interval spent in GC, or NaN if unmeasurable. */
    public double gcOverheadRatio() {
        return sampleIntervalMs > 0
                ? (double) gcTimeDeltaMs / sampleIntervalMs
                : Double.NaN;
    }

    public boolean hasOldGen() {
        return oldGenMaxBytes > 0;
    }

    public boolean hasFrameP95() {
        return frameP95Ms >= 0;
    }

    public boolean hasQueueDepth() {
        return meshingQueueDepth >= 0;
    }

    public boolean hasAllocRate() {
        return allocRateBytesPerSec >= 0;
    }

    /** One-line log form, DebugModule style. */
    public String describe() {
        return "heap=" + pct(heapRatio())
                + " oldgen=" + pct(oldGenRatio())
                + " gc=" + pct(gcOverheadRatio())
                + " alloc=" + (hasAllocRate()
                        ? Math.round(allocRateBytesPerSec / 1_048_576.0) + "MB/s" : "?")
                + " queue=" + (hasQueueDepth() ? meshingQueueDepth : "?")
                + " frameP95=" + (hasFrameP95() ? Math.round(frameP95Ms) + "ms" : "?")
                + " chunks=" + (loadedChunks >= 0 ? loadedChunks : "?");
    }

    private static String pct(double ratio) {
        return Double.isNaN(ratio) ? "?" : Math.round(ratio * 100.0) + "%";
    }

    public static Builder builder(long timestampMs) {
        return new Builder(timestampMs);
    }

    /** Convenience builder; every signal starts UNKNOWN. */
    public static final class Builder {
        private final long timestampMs;
        private long heapUsedBytes;
        private long heapMaxBytes;
        private long oldGenUsedBytes = UNKNOWN_LONG;
        private long oldGenMaxBytes = UNKNOWN_LONG;
        private long gcTimeDeltaMs;
        private long gcCountDelta;
        private long sampleIntervalMs;
        private double allocRateBytesPerSec = UNKNOWN_DOUBLE;
        private long directBytes = UNKNOWN_LONG;
        private double frameP95Ms = UNKNOWN_DOUBLE;
        private int meshingQueueDepth = UNKNOWN_INT;
        private int loadedChunks = UNKNOWN_INT;

        private Builder(long timestampMs) {
            this.timestampMs = timestampMs;
        }

        public Builder heap(long usedBytes, long maxBytes) {
            this.heapUsedBytes = usedBytes;
            this.heapMaxBytes = maxBytes;
            return this;
        }

        public Builder oldGen(long usedBytes, long maxBytes) {
            this.oldGenUsedBytes = usedBytes;
            this.oldGenMaxBytes = maxBytes;
            return this;
        }

        public Builder gc(long timeDeltaMs, long countDelta, long intervalMs) {
            this.gcTimeDeltaMs = timeDeltaMs;
            this.gcCountDelta = countDelta;
            this.sampleIntervalMs = intervalMs;
            return this;
        }

        public Builder allocRateBytesPerSec(double rate) {
            this.allocRateBytesPerSec = rate;
            return this;
        }

        public Builder directBytes(long bytes) {
            this.directBytes = bytes;
            return this;
        }

        public Builder frameP95Ms(double ms) {
            this.frameP95Ms = ms;
            return this;
        }

        public Builder meshingQueueDepth(int depth) {
            this.meshingQueueDepth = depth;
            return this;
        }

        public Builder loadedChunks(int chunks) {
            this.loadedChunks = chunks;
            return this;
        }

        public MetricsSnapshot build() {
            return new MetricsSnapshot(timestampMs, heapUsedBytes, heapMaxBytes,
                    oldGenUsedBytes, oldGenMaxBytes, gcTimeDeltaMs, gcCountDelta,
                    sampleIntervalMs, allocRateBytesPerSec, directBytes,
                    frameP95Ms, meshingQueueDepth, loadedChunks);
        }
    }
}
