package com.arzh.vexor.client.render.extras;

import com.arzh.vexor.culling.DecisionCounters;

/**
 * Deterministic per-frame particle admission: density percent via a
 * Bresenham-style accumulator (exact long-run ratio, no randomness),
 * plus an optional hard cap. Cap 0 / density 100 = admit all (vanilla).
 */
public final class ParticleBudgeter {
    private final ClientExtrasSettings settings;
    private final DecisionCounters counters = new DecisionCounters();
    private long accumulator;
    private long frame = -1;
    private int admittedThisFrame;

    public ParticleBudgeter(ClientExtrasSettings settings) {
        this.settings = settings;
    }
    public DecisionCounters counters() { return counters; }

    public boolean admit(long currentFrame) {
        if (currentFrame != frame) { frame = currentFrame; admittedThisFrame = 0; }
        if (!settings.extrasEnabled) { counters.drawn.incrementAndGet(); return true; }
        if (settings.particleCapPerFrame > 0
                && admittedThisFrame >= settings.particleCapPerFrame) {
            counters.skippedDistance.incrementAndGet(); return false;
        }
        accumulator += settings.particleDensityPercent;
        if (accumulator >= 100) {
            accumulator -= 100;
            admittedThisFrame++;
            counters.drawn.incrementAndGet(); return true;
        }
        counters.skippedOccluded.incrementAndGet(); return false;
    }
}
