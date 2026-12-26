package com.arzh.vexor.culling;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Pure decision core for entity occlusion/distance culling.
 * Order: gate off -> draw; exempt or near -> draw; beyond size-scaled
 * distance cap (with hysteresis) -> skip; occlusion probe (budgeted,
 * TTL-cached) -> skip only if blocked. Any sampler failure -> draw
 * (fail-open) and counts toward the gate latch.
 */
public final class EntityVisibilityArbiter {
    /** Inside half a 16-block section, probing costs more than drawing. */
    public static final double NEAR_EXEMPT_BLOCKS = 8.0;
    /** ~100 ms at 60 fps: amortises probes, un-hides promptly. */
    public static final long VERDICT_TTL_FRAMES = 6;
    /** Distance-cap hysteresis band, prevents edge flicker. */
    public static final double HYSTERESIS_BLOCKS = 2.0;

    private record Verdict(boolean occluded, long frame) { }

    private final FeatureSwitch gate;
    private final RenderDistancePolicy distancePolicy;
    private final SightLineSampler sampler;
    private final int probeBudgetPerFrame;
    private final DecisionCounters counters = new DecisionCounters();
    private final Map<Long, Verdict> verdicts = new HashMap<>();
    private final Map<Long, Boolean> wasDistanceSkipped = new HashMap<>();
    private long currentFrame = -1;
    private int probesThisFrame;

    public EntityVisibilityArbiter(FeatureSwitch gate,
                                   RenderDistancePolicy distancePolicy,
                                   SightLineSampler sampler,
                                   int probeBudgetPerFrame) {
        this.gate = Objects.requireNonNull(gate);
        this.distancePolicy = Objects.requireNonNull(distancePolicy);
        this.sampler = Objects.requireNonNull(sampler);
        this.probeBudgetPerFrame = Math.max(0, probeBudgetPerFrame);
    }

    public DecisionCounters counters() { return counters; }

    /** True = draw this entity this frame. Never throws. */
    public boolean shouldDraw(EntityProbe probe, double camX, double camY,
                              double camZ, long frame) {
        if (frame != currentFrame) { currentFrame = frame; probesThisFrame = 0; }
        if (!gate.active()) { counters.drawn.incrementAndGet(); return true; }
        if (probe.exempt()) { counters.exempt.incrementAndGet(); return true; }
        double distSq = probe.bounds().distanceSquaredTo(camX, camY, camZ);
        if (distSq <= NEAR_EXEMPT_BLOCKS * NEAR_EXEMPT_BLOCKS) {
            counters.drawn.incrementAndGet(); return true;
        }
        double dist = Math.sqrt(distSq);
        double cap = distancePolicy.capFor(probe.bounds());
        boolean wasSkipped = wasDistanceSkipped.getOrDefault(probe.entityId(), false);
        double effectiveCap = wasSkipped ? cap - HYSTERESIS_BLOCKS : cap;
        if (dist > effectiveCap) {
            wasDistanceSkipped.put(probe.entityId(), true);
            counters.skippedDistance.incrementAndGet(); return false;
        }
        wasDistanceSkipped.put(probe.entityId(), false);
        Verdict cached = verdicts.get(probe.entityId());
        if (cached != null && frame - cached.frame() < VERDICT_TTL_FRAMES) {
            counters.cacheHits.incrementAndGet();
            if (cached.occluded()) { counters.skippedOccluded.incrementAndGet(); return false; }
            counters.drawn.incrementAndGet(); return true;
        }
        if (probesThisFrame >= probeBudgetPerFrame) {
            counters.probeBudgetExhausted.incrementAndGet();
            counters.drawn.incrementAndGet(); return true; // fail-open
        }
        probesThisFrame++;
        boolean blocked;
        try {
            blocked = sampler.blocked(camX, camY, camZ, probe.bounds());
        } catch (Throwable t) {
            counters.failures.incrementAndGet();
            gate.recordFailure(t);
            counters.drawn.incrementAndGet(); return true; // fail-open
        }
        verdicts.put(probe.entityId(), new Verdict(blocked, frame));
        if (blocked) { counters.skippedOccluded.incrementAndGet(); return false; }
        counters.drawn.incrementAndGet(); return true;
    }

    /** Drop cached state (dimension change / shutdown). */
    public void clear() { verdicts.clear(); wasDistanceSkipped.clear(); }
}
