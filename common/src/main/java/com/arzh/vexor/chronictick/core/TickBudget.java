package com.arzh.vexor.chronictick.core;

/**
 * A single tick's time allowance.
 *
 * <p>Work is first checked against an estimate (so a scheduler can defer a
 * job that plainly will not fit) and then charged its measured cost. The
 * budget never goes negative in {@link #remainingNanos()}; overspend is
 * reported separately through {@link #overrunNanos()} instead of being
 * hidden, because one oversized job must still be allowed to finish.
 */
public final class TickBudget {
    private final long allowanceNanos;
    private long spentNanos;
    private int chargedJobs;

    public TickBudget(long allowanceNanos) {
        if (allowanceNanos < 0L) {
            throw new IllegalArgumentException("allowanceNanos must be >= 0: " + allowanceNanos);
        }
        this.allowanceNanos = allowanceNanos;
    }

    public long allowanceNanos() {
        return allowanceNanos;
    }

    public long spentNanos() {
        return spentNanos;
    }

    public int chargedJobs() {
        return chargedJobs;
    }

    public long remainingNanos() {
        return Math.max(0L, allowanceNanos - spentNanos);
    }

    public long overrunNanos() {
        return Math.max(0L, spentNanos - allowanceNanos);
    }

    public boolean isExhausted() {
        return spentNanos >= allowanceNanos;
    }

    /** True when a job with this estimated cost fits in what is left. */
    public boolean fits(long estimatedNanos) {
        if (estimatedNanos < 0L) {
            throw new IllegalArgumentException("estimatedNanos must be >= 0: " + estimatedNanos);
        }
        return estimatedNanos <= remainingNanos();
    }

    /** Fraction of the allowance spent, in {@code [0, +inf)}; 0 for a zero budget with no spend. */
    public double spentFraction() {
        if (allowanceNanos == 0L) {
            return spentNanos == 0L ? 0.0 : Double.POSITIVE_INFINITY;
        }
        return (double) spentNanos / (double) allowanceNanos;
    }

    /** Charges measured work. Negative measurements (clock quirks) count as zero. */
    public void charge(long actualNanos) {
        spentNanos += Math.max(0L, actualNanos);
        chargedJobs++;
    }
}
