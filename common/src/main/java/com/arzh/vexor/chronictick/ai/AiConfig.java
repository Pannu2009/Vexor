package com.arzh.vexor.chronictick.ai;

/**
 * Toggles for the AI/entity area (spec sections 5 and 10).
 *
 * <p>Defaults are parity-safe: optimizations that only reuse a result while
 * every input they depend on is provably unchanged default on, while the
 * idle-entity skip (which depends on caller-supplied proofs about a whole
 * entity) defaults off as experimental. Turning a master switch off makes
 * every dependent check report disabled, which callers must treat as
 * "do the vanilla work".
 */
public record AiConfig(
        boolean aiEnabled,
        boolean entityEnabled,
        boolean goalConditionCache,
        boolean senseGate,
        boolean visibilityCache,
        boolean pathProbeCache,
        boolean movementChecks,
        boolean statusChecks,
        boolean spatialQueries,
        boolean idleEntitySkip) {

    public static AiConfig defaults() {
        return new AiConfig(true, true, true, true, true, true, true, true, true, false);
    }

    public static AiConfig disabled() {
        return new AiConfig(false, false, false, false, false, false, false, false, false, false);
    }

    public boolean canCacheGoalConditions() {
        return aiEnabled && goalConditionCache;
    }

    public boolean canGateSenses() {
        return aiEnabled && senseGate;
    }

    public boolean canCacheVisibility() {
        return aiEnabled && visibilityCache;
    }

    public boolean canCachePathProbes() {
        return aiEnabled && pathProbeCache;
    }

    public boolean canSkipMovementChecks() {
        return entityEnabled && movementChecks;
    }

    public boolean canSkipStatusChecks() {
        return entityEnabled && statusChecks;
    }

    public boolean canUseSpatialQueries() {
        return entityEnabled && spatialQueries;
    }

    /** Experimental and off by default; see {@link EntityTickGate}. */
    public boolean canSkipIdleEntities() {
        return entityEnabled && idleEntitySkip;
    }
}
