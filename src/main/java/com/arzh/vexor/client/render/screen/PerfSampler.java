package com.arzh.vexor.client.render.screen;

import java.lang.management.ManagementFactory;
import java.util.function.LongSupplier;

/**
 * Pure-Java performance sampler behind the overlay.
 *
 * <p>Frame durations go into a fixed ring buffer. Current FPS is the last
 * frame, average FPS is 1/mean(frame time) over the window, min FPS is
 * 1/slowest frame in the window — so a single hitch shows up in min but
 * barely moves the average, which is the behaviour a player expects when
 * judging smoothness.
 *
 * <p>CPU and RAM sources are injectable so the maths is testable without a
 * live JVM workload. Defaults read the process CPU load from the
 * {@code com.sun.management} MXBean when present (unknown = -1 otherwise)
 * and heap figures from {@link Runtime}.
 */
public final class PerfSampler {

    /** Supplies CPU load as a fraction 0..1, or a negative value if unknown. */
    @FunctionalInterface
    public interface CpuSource {
        double processLoadFraction();
    }

    /** Supplies heap figures in bytes: {used, max}. */
    @FunctionalInterface
    public interface RamSource {
        long[] usedAndMaxBytes();
    }

    /** Immutable readout for one overlay repaint. */
    public record Reading(double currentFps, double averageFps, double minFps,
                          double cpuPercent, long ramUsedBytes, long ramMaxBytes) {}

    // 240 frames ≈ 4 s at 60 FPS: long enough that min-FPS means "worst
    // recent hitch", short enough to recover quickly after a loading spike.
    public static final int DEFAULT_WINDOW_FRAMES = 240;

    private final long[] frameNanos;
    private final LongSupplier nanoClock;
    private final CpuSource cpuSource;
    private final RamSource ramSource;

    private int head;        // next write slot
    private int count;       // valid entries, capped at window size
    private long lastFrameStart = -1L;

    public PerfSampler() {
        this(DEFAULT_WINDOW_FRAMES, System::nanoTime,
                PerfSampler::defaultCpuFraction, PerfSampler::defaultRam);
    }

    public PerfSampler(int windowFrames, LongSupplier nanoClock,
                       CpuSource cpuSource, RamSource ramSource) {
        if (windowFrames < 1) {
            throw new IllegalArgumentException("windowFrames must be >= 1");
        }
        this.frameNanos = new long[windowFrames];
        this.nanoClock = nanoClock;
        this.cpuSource = cpuSource;
        this.ramSource = ramSource;
    }

    /** Call once per rendered frame; duration is measured between calls. */
    public void onFrame() {
        long now = nanoClock.getAsLong();
        if (lastFrameStart >= 0L) {
            recordFrameDuration(now - lastFrameStart);
        }
        lastFrameStart = now;
    }

    /**
     * Forget every recorded frame and disarm the wall clock. Callers
     * must call this when sampling resumes after a gap (overlay toggled
     * back on, world load): without it the first {@link #onFrame()}
     * after the gap records the whole gap as one frame and poisons
     * average/min FPS for a full window.
     */
    public void reset() {
        head = 0;
        count = 0;
        lastFrameStart = -1L;
    }

    /** Records an explicit frame duration (also the test entry point). */
    public void recordFrameDuration(long nanos) {
        if (nanos <= 0L) {
            return; // clock granularity artefacts carry no information
        }
        frameNanos[head] = nanos;
        head = (head + 1) % frameNanos.length;
        if (count < frameNanos.length) {
            count++;
        }
    }

    public Reading reading() {
        double current = 0.0;
        double average = 0.0;
        double min = 0.0;
        if (count > 0) {
            long total = 0L;
            long slowest = 0L;
            for (int i = 0; i < count; i++) {
                long d = frameNanos[i];
                total += d;
                if (d > slowest) {
                    slowest = d;
                }
            }
            long last = frameNanos[(head - 1 + frameNanos.length) % frameNanos.length];
            current = 1_000_000_000.0 / last;
            average = 1_000_000_000.0 / (total / (double) count);
            min = 1_000_000_000.0 / slowest;
        }
        double cpuFraction = cpuSource.processLoadFraction();
        // Unknown stays -1; a known load is clamped to 0..100 so a
        // multi-core-normalisation quirk can never print e.g. 340%.
        double cpuPercent = cpuFraction < 0.0 || Double.isNaN(cpuFraction)
                ? -1.0 : Math.min(100.0, cpuFraction * 100.0);
        long[] ram = ramSource.usedAndMaxBytes();
        long ramUsed = ram != null && ram.length > 0 ? Math.max(0L, ram[0]) : 0L;
        long ramMax = ram != null && ram.length > 1 ? Math.max(ramUsed, ram[1]) : ramUsed;
        return new Reading(current, average, min, cpuPercent, ramUsed, ramMax);
    }

    private static double defaultCpuFraction() {
        try {
            java.lang.management.OperatingSystemMXBean bean =
                    ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof com.sun.management.OperatingSystemMXBean sunBean) {
                return sunBean.getProcessCpuLoad();
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Fall through to unknown; overlay prints "--" for CPU.
        }
        return -1.0;
    }

    private static long[] defaultRam() {
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        return new long[]{used, runtime.maxMemory()};
    }
}
