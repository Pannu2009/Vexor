package com.arzh.vexor.client.render.host.settings;

import com.arzh.vexor.client.render.screen.PerfSampler;

import java.util.Objects;

/**
 * Pure-Java frame-stats hook behind the performance overlay: feed it one
 * call per rendered frame, read a {@link Snapshot} when repainting.
 * No Minecraft types; the GUI overlay formats the snapshot.
 *
 * <p>This wraps {@link PerfSampler} rather than reimplementing it. The
 * sampler already does exactly the required maths — fixed ring buffer,
 * current FPS from the last frame, average FPS as 1/mean frame time, min
 * FPS from the slowest frame in the window, process CPU load from the
 * {@code com.sun.management} operating-system MXBean (unknown reported as
 * -1 when the bean is unavailable), and heap used/max from {@link
 * Runtime} — and it is already tested. Duplicating that here would create
 * a second stats model to drift, which is the failure this lane exists to
 * remove from settings. The hook adds only what the sampler lacks: an
 * explicit-duration entry point as the primary API, RAM in megabytes, and
 * optional gating on {@link UnifiedSettings#perfOverlay}.
 *
 * <p>When bound to settings, frames are recorded only while the overlay
 * is enabled, so a disabled overlay costs one boolean check per frame.
 * The window therefore starts filling when the overlay is switched on;
 * the first snapshot after enabling covers however many frames have been
 * recorded since, which is the honest readout for that moment.
 */
public final class OverlayHook {

    /**
     * Immutable readout for one overlay repaint. {@code cpuPercent} is
     * -1 when the process CPU load is unavailable. RAM figures are
     * mebibytes (bytes / 1048576), the unit overlay readouts conventionally
     * label MB. FPS figures are 0 until the first frame is recorded.
     */
    public record Snapshot(double currentFps, double averageFps, double minFps,
                           double cpuPercent, double ramUsedMb, double ramMaxMb) {}

    private static final double BYTES_PER_MB = 1048576.0;

    private final PerfSampler sampler;
    private final UnifiedSettings settings; // nullable: unbound = always on
    private boolean wasEnabled;

    /** Unbound hook with the sampler's default window and live CPU/RAM. */
    public OverlayHook() {
        this(new PerfSampler(), null);
    }

    /** Hook gated on {@code settings.perfOverlay}, read live each frame. */
    public OverlayHook(UnifiedSettings settings) {
        this(new PerfSampler(), Objects.requireNonNull(settings, "settings"));
    }

    /** Hook over a caller-supplied sampler (tests, custom window/sources). */
    public OverlayHook(PerfSampler sampler, UnifiedSettings settings) {
        this.sampler = Objects.requireNonNull(sampler, "sampler");
        this.settings = settings;
    }

    /** True when frames are being recorded (unbound, or overlay enabled). */
    public boolean isEnabled() {
        return settings == null || settings.perfOverlay;
    }

    /**
     * Record one rendered frame by its duration. Non-positive durations
     * are ignored by the sampler (clock-granularity artefacts).
     */
    public void onFrame(long frameDurationNanos) {
        if (isEnabled()) {
            if (!wasEnabled) {
                sampler.reset();
            }
            wasEnabled = true;
            sampler.recordFrameDuration(frameDurationNanos);
        } else {
            wasEnabled = false;
        }
    }

    /**
     * Record one rendered frame by wall clock: call once per frame and the
     * sampler measures the interval between calls. The first call only
     * arms the clock.
     */
    public void onFrame() {
        if (isEnabled()) {
            if (!wasEnabled) {
                // Sampling was paused while disabled; without a reset
                // the sampler's wall clock would record the whole
                // disabled gap as one giant frame on re-enable.
                sampler.reset();
            }
            wasEnabled = true;
            sampler.onFrame();
        } else {
            wasEnabled = false;
        }
    }

    /** Current stats over the rolling window. */
    public Snapshot snapshot() {
        PerfSampler.Reading r = sampler.reading();
        return new Snapshot(
                r.currentFps(),
                r.averageFps(),
                r.minFps(),
                r.cpuPercent(),
                r.ramUsedBytes() / BYTES_PER_MB,
                r.ramMaxBytes() / BYTES_PER_MB);
    }
}
