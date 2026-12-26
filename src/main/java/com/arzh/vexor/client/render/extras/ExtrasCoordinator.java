package com.arzh.vexor.client.render.extras;

import com.arzh.vexor.culling.DecisionCounters;
import com.arzh.vexor.culling.EntityProbe;
import com.arzh.vexor.culling.EntityVisibilityArbiter;
import com.arzh.vexor.culling.FeatureSwitch;
import com.arzh.vexor.culling.RenderDistancePolicy;
import com.arzh.vexor.culling.SightLineSampler;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Single wiring point between {@link ClientExtrasSettings} and the pure
 * policy objects: entity occlusion/distance advice, particle admission,
 * toast admission, weather density. Each area has its own
 * {@link FeatureSwitch} failure latch, so repeated failures in one area
 * disable only that area and fall back to vanilla behaviour.
 *
 * <p>Fail-open contract: every method returns the vanilla outcome
 * (draw / admit / show / full weather count) when its area is gated
 * off, tripped, misconfigured, or throws. Nothing here throws to the
 * caller.
 *
 * <p>Threading: render thread only. The arbiter and budgeter keep
 * per-frame state without locking, matching how render hooks call them.
 *
 * <p>Defaults are vanilla-preserving because the settings defaults are:
 * distance cap 0 (off), particle cap 0 / density 100, toast cap 0 /
 * coalesce 0, weather level 0. Entity occlusion is the one default-on
 * area, and it still draws anything exempt, near, unprobed, or errored.
 */
public final class ExtrasCoordinator {

    /** Bounded occlusion probes per frame; excess entities draw. */
    public static final int PROBE_BUDGET_PER_FRAME = 256;
    /** Failures before an area's latch trips and it goes vanilla. */
    public static final int FAILURE_LIMIT = 5;

    private final ClientExtrasSettings settings;
    private final SightLineSampler sampler; // nullable: no occlusion source yet
    private final ExtrasCounters counters = new ExtrasCounters();
    private final ParticleBudgeter particleBudgeter;
    private final ToastQueuePolicy toastPolicy;
    private final FeatureSwitch entityGate;
    private final FeatureSwitch particleGate;
    private final FeatureSwitch toastGate;
    private final FeatureSwitch weatherGate;

    private EntityVisibilityArbiter arbiter;
    private double arbiterCapBlocks = Double.NaN;

    public ExtrasCoordinator(ClientExtrasSettings settings, SightLineSampler sampler,
                             Consumer<String> logSink) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.sampler = sampler;
        Consumer<String> log = logSink != null ? logSink : s -> { };
        this.particleBudgeter = new ParticleBudgeter(settings);
        this.toastPolicy = new ToastQueuePolicy(settings);
        this.entityGate = new FeatureSwitch("entity-culling", true, FAILURE_LIMIT, log);
        this.particleGate = new FeatureSwitch("particle-budget", true, FAILURE_LIMIT, log);
        this.toastGate = new FeatureSwitch("toast-queue", true, FAILURE_LIMIT, log);
        this.weatherGate = new FeatureSwitch("weather-density", true, FAILURE_LIMIT, log);
        refresh();
    }

    public ClientExtrasSettings settings() {
        return settings;
    }

    public ExtrasCounters counters() {
        return counters;
    }

    /** True if any area's failure latch has tripped (overlay/debug). */
    public boolean anyGateTripped() {
        return entityGate.tripped() || particleGate.tripped()
                || toastGate.tripped() || weatherGate.tripped();
    }

    /**
     * Re-read settings after the user edits them: sanitise, sync the
     * master gate into each area, and rebuild the arbiter if the
     * distance cap changed (its policy is immutable; rebuilding also
     * drops cached verdicts made under the old cap).
     */
    public void refresh() {
        settings.sanitise();
        boolean on = settings.extrasEnabled;
        entityGate.setEnabled(on);
        particleGate.setEnabled(on);
        toastGate.setEnabled(on);
        weatherGate.setEnabled(on);
        if (arbiter == null || arbiterCapBlocks != settings.entityDistanceCapBlocks) {
            arbiterCapBlocks = settings.entityDistanceCapBlocks;
            arbiter = new EntityVisibilityArbiter(entityGate,
                    new RenderDistancePolicy(arbiterCapBlocks),
                    this::sampleOcclusion, PROBE_BUDGET_PER_FRAME);
        }
    }

    /** Drop cached verdicts (logout / dimension change). */
    public void clear() {
        if (arbiter != null) {
            arbiter.clear();
        }
    }

    private boolean sampleOcclusion(double camX, double camY, double camZ,
                                    com.arzh.vexor.culling.BoundsBox target) {
        // Occlusion toggled off (distance-only mode) or no sampler wired:
        // never report blocked, so only the distance cap can skip.
        if (!settings.entityOcclusionCulling || sampler == null) {
            return false;
        }
        return sampler.blocked(camX, camY, camZ, target);
    }

    /**
     * Entity render advice. True = draw. False only when the entity is
     * beyond its size-scaled distance cap or every sampled sight line
     * to it is blocked, and it is not exempt/near/unprobed/errored.
     */
    public boolean shouldDrawEntity(EntityProbe probe, double camX, double camY,
                                    double camZ, long frame) {
        try {
            if (probe == null || !settings.extrasEnabled
                    || (!settings.entityOcclusionCulling
                        && settings.entityDistanceCapBlocks <= 0)) {
                counters.entityDrawnGateOff.incrementAndGet();
                return true;
            }
            DecisionCounters dc = arbiter.counters();
            long distBefore = dc.skippedDistance.get();
            long occlBefore = dc.skippedOccluded.get();
            long exemptBefore = dc.exempt.get();
            long failBefore = dc.failures.get();
            boolean draw = arbiter.shouldDraw(probe, camX, camY, camZ, frame);
            if (dc.failures.get() > failBefore) {
                counters.entityFailOpen.incrementAndGet();
            } else if (dc.exempt.get() > exemptBefore) {
                counters.entityExempt.incrementAndGet();
            } else if (!draw && dc.skippedDistance.get() > distBefore) {
                counters.entitySkippedDistance.incrementAndGet();
            } else if (!draw && dc.skippedOccluded.get() > occlBefore) {
                counters.entitySkippedOccluded.incrementAndGet();
            } else if (draw) {
                counters.entityDrawn.incrementAndGet();
            }
            return draw;
        } catch (Throwable t) {
            counters.entityFailOpen.incrementAndGet();
            entityGate.recordFailure(t);
            return true;
        }
    }

    /** Particle admission for this frame. True = spawn/draw it. */
    public boolean admitParticle(long frame) {
        try {
            if (!particleGate.active()) {
                counters.particleFailOpen.incrementAndGet();
                return true;
            }
            boolean admit = particleBudgeter.admit(frame);
            if (admit) {
                counters.particleAdmitted.incrementAndGet();
            } else {
                counters.particleRejected.incrementAndGet();
            }
            return admit;
        } catch (Throwable t) {
            counters.particleFailOpen.incrementAndGet();
            particleGate.recordFailure(t);
            return true;
        }
    }

    /**
     * Toast admission. Unknown keys (null/blank) always show: coalescing
     * needs an identity, and guessing one could hide distinct popups.
     */
    public ToastQueuePolicy.Admission admitToast(String key, int currentlyShowing,
                                                 long nowMillis) {
        try {
            if (!toastGate.active() || key == null || key.isBlank()) {
                counters.toastFailOpen.incrementAndGet();
                return ToastQueuePolicy.Admission.SHOW;
            }
            ToastQueuePolicy.Admission admission =
                    toastPolicy.admit(key, currentlyShowing, nowMillis);
            switch (admission) {
                case SHOW -> counters.toastShown.incrementAndGet();
                case COALESCE -> counters.toastCoalesced.incrementAndGet();
                case DROP_FULL -> counters.toastDroppedFull.incrementAndGet();
            }
            return admission;
        } catch (Throwable t) {
            counters.toastFailOpen.incrementAndGet();
            toastGate.recordFailure(t);
            return ToastQueuePolicy.Admission.SHOW;
        }
    }

    /** Weather units to draw for a vanilla count; full count on any doubt. */
    public int weatherCount(int vanillaCount) {
        try {
            if (!weatherGate.active() || vanillaCount <= 0) {
                if (vanillaCount > 0) {
                    counters.weatherFailOpen.incrementAndGet();
                }
                return Math.max(0, vanillaCount);
            }
            int scaled = WeatherDensityPolicy.scaledCount(settings, vanillaCount);
            counters.weatherCalls.incrementAndGet();
            counters.weatherUnitsSaved.addAndGet(Math.max(0, vanillaCount - scaled));
            return scaled;
        } catch (Throwable t) {
            counters.weatherFailOpen.incrementAndGet();
            weatherGate.recordFailure(t);
            return Math.max(0, vanillaCount);
        }
    }
}
