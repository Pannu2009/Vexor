package com.arzh.vexor.tick;

import java.util.Objects;

/**
 * Single coordinator for entity tick/render skipping policy.
 *
 * <p>Decision order is structural: gate off → run; invalid facts → run
 * (fail open); exempt → run; near → run; otherwise distance-band
 * staggering plus a per-tick run budget decide ticking, and the
 * render-skip radius decides rendering. No per-entity state is stored:
 * stagger phase is a hash of the entity id, so nothing leaks on unload.
 *
 * <p>Not thread-safe by design: call from the server tick thread (render
 * decisions may be read from the same call). Counters are thread-safe for
 * diagnostics reads from elsewhere.
 */
public final class TickCoordinator {

    // Band edges in blocks: 2, 4, 6 chunks (chunk = 16 blocks).
    private static final double BAND1_BLOCKS = 32.0;
    private static final double BAND2_BLOCKS = 64.0;
    private static final double BAND3_BLOCKS = 96.0;
    // Tick periods per band: powers of two so phases nest (see design note).
    private static final int PERIOD_NEAR = 1;
    private static final int PERIOD_BAND1 = 2;
    private static final int PERIOD_BAND2 = 4;
    private static final int PERIOD_FAR = 8;

    private final SkipSettings settings;
    private final SkipCounters counters = new SkipCounters();

    private long budgetTick = Long.MIN_VALUE;
    private int budgetSpent;

    public TickCoordinator(SkipSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    public SkipSettings settings() {
        return settings;
    }

    public SkipCounters counters() {
        return counters;
    }

    /**
     * Decide for one entity at {@code nowTick}. Never throws: null or
     * invalid facts fail open to {@link SkipDecision#RUN_BOTH}.
     */
    public SkipDecision decide(EntityFacts facts, long nowTick) {
        if (facts == null || !settings.enabled()) {
            counters.record(SkipDecision.RUN_BOTH, false, false);
            return SkipDecision.RUN_BOTH;
        }
        double distSq = facts.distanceSquared();
        if (Double.isNaN(distSq) || distSq < 0.0) {
            counters.recordFailOpen();
            return SkipDecision.RUN_BOTH;
        }
        boolean exempt = facts.hasExemptionFlag()
                || facts.recentlyHurt(nowTick, settings.hurtWindowTicks());
        if (exempt) {
            counters.record(SkipDecision.RUN_BOTH, true, false);
            return SkipDecision.RUN_BOTH;
        }
        double nearSq = settings.nearRadiusBlocks() * settings.nearRadiusBlocks();
        if (distSq <= nearSq) {
            counters.record(SkipDecision.RUN_BOTH, false, false);
            return SkipDecision.RUN_BOTH;
        }

        boolean render = distSq <= settings.renderSkipRadiusBlocks()
                * settings.renderSkipRadiusBlocks();
        int period = periodFor(distSq);
        boolean tickDue = period == 1
                || Math.floorMod(nowTick + phaseOf(facts.entityId()), period) == 0;
        if (!tickDue) {
            SkipDecision decision = SkipDecision.of(false, render);
            counters.record(decision, false, false);
            return decision;
        }
        if (!spendBudget(nowTick)) {
            SkipDecision decision = SkipDecision.of(false, render);
            counters.record(decision, false, true);
            return decision;
        }
        SkipDecision decision = SkipDecision.of(true, render);
        counters.record(decision, false, false);
        return decision;
    }

    private boolean spendBudget(long nowTick) {
        if (nowTick != budgetTick) {
            budgetTick = nowTick;
            budgetSpent = 0;
        }
        if (budgetSpent >= settings.runBudgetPerTick()) {
            return false;
        }
        budgetSpent++;
        return true;
    }

    /** Tick period for a squared distance beyond the near radius. */
    static int periodFor(double distanceSquared) {
        if (distanceSquared <= BAND1_BLOCKS * BAND1_BLOCKS) {
            return PERIOD_NEAR;
        }
        if (distanceSquared <= BAND2_BLOCKS * BAND2_BLOCKS) {
            return PERIOD_BAND1;
        }
        if (distanceSquared <= BAND3_BLOCKS * BAND3_BLOCKS) {
            return PERIOD_BAND2;
        }
        return PERIOD_FAR;
    }

    /**
     * Deterministic stagger phase from the entity id. SplitMix64-style
     * finaliser (published integer hash, credited here) so sequential ids
     * spread across phases instead of clustering.
     */
    static long phaseOf(long entityId) {
        long z = entityId + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
