/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

import java.util.Objects;

/**
 * Stateless-per-call decision maker for distance-based tick/render scaling.
 *
 * <p>Safety contract, in priority order:
 * <ol>
 *   <li>Config disabled &rarr; always {@link Decision#fullRate()}.</li>
 *   <li>Exempt / targeted / recently-active subject &rarr; always full rate.</li>
 *   <li>NaN distance &rarr; full rate (fail open, never freeze on bad data).</li>
 *   <li>Otherwise the band decides the tick interval and render tier.</li>
 * </ol>
 *
 * <p>Tick staggering is deterministic: the subject id is first run through
 * a 64-bit mix (so ids whose low bits are correlated — packed block
 * positions share their low bits across a whole floor at one Y level —
 * still spread evenly), then a subject with interval N ticks when
 * {@code floorMod(mix(id), N) == floorMod(tick, N)}. The same subject
 * always lands on the same phase. No catch-up work is implied — a skipped
 * tick is skipped, which is exactly why this feature is opt-in and why the
 * integrator must only apply it to allowlisted work (see INTEGRATION.md).
 *
 * <p>Not thread-safe (stats counters). Use one instance per thread/level,
 * or synchronize externally.
 */
public final class ImmersivePolicy {

    private final ImmersiveConfig config;
    private long evaluations;
    private long tickSkips;
    private long renderSkips;
    private long overrides;

    public ImmersivePolicy(ImmersiveConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    public ImmersiveConfig config() {
        return config;
    }

    /** Evaluate using the raw distance band. */
    public Decision evaluate(Subject subject, long tick) {
        Objects.requireNonNull(subject, "subject");
        DistanceBand band = DistanceBand.fromDistanceSquared(subject.distanceSquared(), config);
        return evaluate(subject, tick, band);
    }

    /**
     * Evaluate with a caller-supplied band, e.g. from {@link BandTracker}
     * hysteresis. The safety contract above still applies first.
     */
    public Decision evaluate(Subject subject, long tick, DistanceBand band) {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(band, "band");
        evaluations++;

        if (!config.enabled()) {
            // Default OFF is vanilla plus existing culling, never
            // anti-culling: tick at full rate, but a subject already
            // known invisible stays render-skipped.
            return subject.visible()
                    ? Decision.fullRate()
                    : new Decision(DistanceBand.NEAR, true, 1, RenderTier.SKIP, false);
        }
        if (subject.hasOverride() || Double.isNaN(subject.distanceSquared())) {
            overrides++;
            // Tick at full rate; an invisible subject still need not be drawn.
            RenderTier tier = subject.visible() ? RenderTier.FULL : RenderTier.SKIP;
            if (tier == RenderTier.SKIP) {
                renderSkips++;
            }
            return new Decision(DistanceBand.NEAR, true, 1, tier, false);
        }

        // Kind guard: only explicitly allowlisted kinds may tick-scale.
        // Generic/protected entities, functional block entities, and
        // particles (whose lifetime is their tick count) always tick at
        // full rate, whatever flags the integrator remembered to set.
        int interval = subject.kind().mayTickScale() ? config.tickIntervalFor(band) : 1;
        boolean tickNow = interval <= 1
                || Math.floorMod(mix(subject.id()), interval) == Math.floorMod(tick, interval);
        if (!tickNow) {
            tickSkips++;
        }

        RenderTier tier = renderTierFor(subject, band);
        if (tier == RenderTier.SKIP) {
            renderSkips++;
        }
        boolean scaled = interval > 1 || tier != RenderTier.FULL;
        return new Decision(band, tickNow, interval, tier, scaled);
    }

    /**
     * Splitmix-style 64-bit finalizer: avalanches every input bit into the
     * low bits the phase calculation reads. Without it, packed block
     * positions (Y in the low bits) at one Y level would all share a phase
     * for power-of-two intervals and tick in one spike.
     */
    static long mix(long id) {
        long z = id + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private RenderTier renderTierFor(Subject subject, DistanceBand band) {
        if (!subject.visible()) {
            return RenderTier.SKIP;
        }
        if (!subject.kind().mayRenderScale()) {
            return RenderTier.FULL;
        }
        return switch (band) {
            case NEAR -> RenderTier.FULL;
            case MID -> RenderTier.REDUCED;
            case FAR -> RenderTier.MINIMAL;
            case EXTREME -> subject.kind().maySkipRenderAtExtreme()
                    ? RenderTier.SKIP
                    : RenderTier.MINIMAL;
        };
    }

    /** Point-in-time copy of the counters since construction / last reset. */
    public Stats stats() {
        return new Stats(evaluations, tickSkips, renderSkips, overrides);
    }

    public void resetStats() {
        evaluations = 0;
        tickSkips = 0;
        renderSkips = 0;
        overrides = 0;
    }

    public record Stats(long evaluations, long tickSkips, long renderSkips, long overrides) {
        /** Fraction of evaluations whose tick was skipped, 0 when nothing evaluated. */
        public double tickSkipRatio() {
            return evaluations == 0 ? 0.0 : (double) tickSkips / evaluations;
        }
    }
}
