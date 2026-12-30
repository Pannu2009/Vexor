package com.arzh.vexor.chronicx.host.core;

/**
 * Decides, once per frame, whether vanilla terrain draws may be cancelled
 * and replaced by ChronicX draws (spec sections 5.4, 10.2, 10.4).
 *
 * <p>Safety shape: entering suppression is slow (coverage must hold for
 * {@code suppressStableFrames} consecutive frames, draw sink ready, no
 * known renderer conflict), leaving it is instant (any gate failure this
 * frame means vanilla draws this frame). A partial ChronicX world is
 * never shown in place of a complete vanilla one.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 10.2, 10.4.
 * Clean-room: spec + general knowledge only.
 */
public final class SuppressionPolicy {

    public enum Decision {
        /** Mode OFF: ChronicX idle, vanilla draws. */
        VANILLA_IDLE,
        /** Tracking/meshing only, vanilla draws (parity-check mode). */
        OBSERVE_ONLY,
        /** Cancel vanilla section-layer draws, ChronicX draws instead. */
        SUPPRESS_AND_DRAW,
        /** Suppression was wanted but a gate failed; vanilla draws. */
        FALLBACK_TO_VANILLA
    }

    public enum FallbackReason {
        NONE,
        COVERAGE_BELOW_THRESHOLD,
        NOT_YET_STABLE,
        DRAW_SINK_NOT_READY,
        RENDERER_CONFLICT,
        NO_LEVEL
    }

    public record Verdict(Decision decision, FallbackReason reason, int stableFrames) {
        public boolean suppressVanilla() {
            return decision == Decision.SUPPRESS_AND_DRAW;
        }
    }

    private int stableFrames;

    /**
     * @param config         validated host config
     * @param coverage       ready-or-empty fraction of visible sections, 0..1
     * @param drawSinkReady  GPU/shader lane can actually draw every layer
     * @param rendererConflict another terrain/shader renderer detected
     * @param levelPresent   a client level is loaded
     */
    public Verdict evaluate(HostConfig config, double coverage,
                            boolean drawSinkReady, boolean rendererConflict,
                            boolean levelPresent) {
        if (config.mode() == HostMode.OFF) {
            stableFrames = 0;
            return new Verdict(Decision.VANILLA_IDLE, FallbackReason.NONE, 0);
        }
        if (config.mode() == HostMode.OBSERVE) {
            stableFrames = 0;
            return new Verdict(Decision.OBSERVE_ONLY, FallbackReason.NONE, 0);
        }
        // SUPPRESS requested: every gate must hold, every frame.
        FallbackReason failure = null;
        if (!levelPresent) {
            failure = FallbackReason.NO_LEVEL;
        } else if (rendererConflict) {
            failure = FallbackReason.RENDERER_CONFLICT;
        } else if (!drawSinkReady) {
            failure = FallbackReason.DRAW_SINK_NOT_READY;
        } else if (coverage < config.suppressMinCoverage()) {
            failure = FallbackReason.COVERAGE_BELOW_THRESHOLD;
        }
        if (failure != null) {
            stableFrames = 0;
            return new Verdict(Decision.FALLBACK_TO_VANILLA, failure, 0);
        }
        stableFrames++;
        if (stableFrames < config.suppressStableFrames()) {
            return new Verdict(Decision.FALLBACK_TO_VANILLA,
                    FallbackReason.NOT_YET_STABLE, stableFrames);
        }
        return new Verdict(Decision.SUPPRESS_AND_DRAW, FallbackReason.NONE, stableFrames);
    }

    /** Force re-stabilisation, e.g. after dimension change or reload. */
    public void reset() {
        stableFrames = 0;
    }

    public int stableFrames() {
        return stableFrames;
    }
}
