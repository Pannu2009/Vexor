package com.arzh.vexor.chronicx.host.core;

/**
 * Per-frame time + byte budget for main-thread work such as snapshot
 * capture and GPU upload (spec sections 3.3, 7.3, 10.3). Work that does
 * not fit is deferred to the next frame, nearest-first ordering is the
 * caller's queue's job. The clock is injectable so tests are exact.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 7.3, 9.
 * Clean-room: spec + general knowledge only.
 */
public final class FrameBudget {

    @FunctionalInterface
    public interface NanoClock {
        long nanoTime();
    }

    private final long maxNanos;
    private final long maxBytes;
    private final NanoClock clock;

    private long frameStartNanos;
    private long bytesUsed;
    private boolean started;

    public FrameBudget(long maxNanos, long maxBytes, NanoClock clock) {
        if (maxNanos < 0 || maxBytes < 0) {
            throw new IllegalArgumentException("budget must be >= 0");
        }
        this.maxNanos = maxNanos;
        this.maxBytes = maxBytes;
        this.clock = clock;
    }

    public static FrameBudget ofMillisAndBytes(double millis, long bytes) {
        return new FrameBudget((long) (millis * 1_000_000.0), bytes, System::nanoTime);
    }

    /** Start a new frame; call once per rendered frame before spending. */
    public void beginFrame() {
        frameStartNanos = clock.nanoTime();
        bytesUsed = 0L;
        started = true;
    }

    /**
     * True when another unit of work may start. At least one unit per
     * frame is always allowed when nothing has been spent yet, so a tiny
     * budget can slow work down but never starve it forever.
     */
    public boolean hasRoom() {
        if (!started) {
            return true;
        }
        if (bytesUsed == 0L && elapsedNanos() == 0L) {
            return true;
        }
        return elapsedNanos() < maxNanos && bytesUsed < maxBytes;
    }

    /** Record spent bytes after doing a unit of work. */
    public void spendBytes(long bytes) {
        if (bytes < 0) {
            throw new IllegalArgumentException("bytes must be >= 0");
        }
        bytesUsed += bytes;
    }

    public long elapsedNanos() {
        return started ? Math.max(0L, clock.nanoTime() - frameStartNanos) : 0L;
    }

    public long bytesUsed() {
        return bytesUsed;
    }

    public long maxNanos() {
        return maxNanos;
    }

    public long maxBytes() {
        return maxBytes;
    }
}
