package com.arzh.vexor.feature.memory;

/**
 * Pure lazy-load decision for startup work. No Minecraft dependency; the
 * adapter supplies the facts, this class only judges them.
 *
 * <p>Fail-open to vanilla: anything unknown, unproven, or unsafe loads
 * eagerly exactly as it would without this feature. Deferral is allowed
 * only when every safety condition is affirmatively true and the saving
 * is worth the added machinery, so a wrong or missing fact can cost
 * startup time but never correctness.
 */
public final class StartupLogic {
    /** Below this load cost, deferring saves nothing measurable. */
    public static final double MIN_DEFERRABLE_LOAD_MS = 1.0;
    /** At/above this retained size, deferring is worth it even if fast. */
    public static final long MIN_DEFERRABLE_RETAINED_BYTES = 256L * 1024L;
    /** Budget for one idle deferred-work slice on the client thread. */
    public static final double DEFERRED_SLICE_BUDGET_MS = 4.0;

    public enum Action { LOAD_NOW, DEFER_UNTIL_FIRST_USE, ALREADY_LOADED }

    /** Why the decision came out as it did; for logs and settings display. */
    public enum Reason {
        SAFE_TO_DEFER,
        DISABLED,
        FORCED_EAGER,
        REQUIRED_BEFORE_FIRST_USE,
        REGISTERS_OR_SIDE_EFFECTS,
        NO_FIRST_USE_HOOK,
        INIT_NOT_THREAD_SAFE,
        NOT_RELOAD_SAFE,
        INVALID_ESTIMATE,
        TOO_CHEAP_TO_DEFER,
        FIRST_USE_REQUESTED,
        ALREADY_LOADED
    }

    /**
     * Facts about one deferrable unit of startup work, as proven by the
     * adapter. Every boolean must be affirmatively established, not
     * assumed: when in doubt the adapter passes the unsafe value.
     *
     * @param enabled feature switch for this unit
     * @param forcedEager config or compat rule demands eager loading
     * @param requiredBeforeFirstUse something during boot, registry freeze,
     *        datapack validation, or title-screen setup reads this before
     *        any first-use hook could run
     * @param registersContentOrSideEffects loading registers content or has
     *        other observable side effects whose timing matters
     * @param firstUseHookAvailable every read path can synchronously trigger
     *        the load before the value is used; no path can observe the
     *        unloaded state
     * @param threadSafeIdempotentInit lazy init is safe under concurrent
     *        first use and running it once is indistinguishable from the
     *        eager load
     * @param reloadSafeOrInvalidated a resource/datapack reload either does
     *        not affect this unit or reliably invalidates the deferred state
     * @param alreadyLoaded the load has already happened
     * @param firstUseRequested a caller needs the value now
     * @param estimatedLoadMs measured/estimated eager load cost; must be
     *        finite and &gt;= 0, anything else is treated as unknown
     * @param estimatedRetainedBytes memory retained once loaded; &gt;= 0
     */
    public record Candidate(boolean enabled,
                            boolean forcedEager,
                            boolean requiredBeforeFirstUse,
                            boolean registersContentOrSideEffects,
                            boolean firstUseHookAvailable,
                            boolean threadSafeIdempotentInit,
                            boolean reloadSafeOrInvalidated,
                            boolean alreadyLoaded,
                            boolean firstUseRequested,
                            double estimatedLoadMs,
                            long estimatedRetainedBytes) {}

    public record Decision(Action action, Reason reason) {
        public boolean canDefer() {
            return action == Action.DEFER_UNTIL_FIRST_USE;
        }
    }

    private StartupLogic() {}

    private static Decision now(Reason reason) {
        return new Decision(Action.LOAD_NOW, reason);
    }

    /** Decide with the default worth-it thresholds. */
    public static Decision decide(Candidate candidate) {
        return decide(candidate, MIN_DEFERRABLE_LOAD_MS, MIN_DEFERRABLE_RETAINED_BYTES);
    }

    /**
     * Decide whether one unit may defer until first use. Checks run from
     * most to least fundamental so the reason names the first blocker.
     *
     * @param minLoadMs defer only at/above this load cost (or the byte floor)
     * @param minRetainedBytes defer only at/above this retained size (or the
     *        cost floor); invalid thresholds fall back to the defaults
     */
    public static Decision decide(Candidate candidate, double minLoadMs, long minRetainedBytes) {
        if (candidate == null) return now(Reason.INVALID_ESTIMATE);
        if (candidate.alreadyLoaded()) {
            return new Decision(Action.ALREADY_LOADED, Reason.ALREADY_LOADED);
        }
        if (candidate.firstUseRequested()) return now(Reason.FIRST_USE_REQUESTED);
        if (!candidate.enabled()) return now(Reason.DISABLED);
        if (candidate.forcedEager()) return now(Reason.FORCED_EAGER);
        if (candidate.requiredBeforeFirstUse()) return now(Reason.REQUIRED_BEFORE_FIRST_USE);
        if (candidate.registersContentOrSideEffects()) return now(Reason.REGISTERS_OR_SIDE_EFFECTS);
        if (!candidate.firstUseHookAvailable()) return now(Reason.NO_FIRST_USE_HOOK);
        if (!candidate.threadSafeIdempotentInit()) return now(Reason.INIT_NOT_THREAD_SAFE);
        if (!candidate.reloadSafeOrInvalidated()) return now(Reason.NOT_RELOAD_SAFE);
        if (!Double.isFinite(candidate.estimatedLoadMs()) || candidate.estimatedLoadMs() < 0
                || candidate.estimatedRetainedBytes() < 0) {
            return now(Reason.INVALID_ESTIMATE);
        }
        double costFloor = (Double.isFinite(minLoadMs) && minLoadMs >= 0)
                ? minLoadMs : MIN_DEFERRABLE_LOAD_MS;
        long byteFloor = minRetainedBytes >= 0
                ? minRetainedBytes : MIN_DEFERRABLE_RETAINED_BYTES;
        if (candidate.estimatedLoadMs() < costFloor
                && candidate.estimatedRetainedBytes() < byteFloor) {
            return now(Reason.TOO_CHEAP_TO_DEFER);
        }
        return new Decision(Action.DEFER_UNTIL_FIRST_USE, Reason.SAFE_TO_DEFER);
    }

    /** Convenience for adapters that only need the yes/no. */
    public static boolean canDefer(Candidate candidate) {
        return decide(candidate).canDefer();
    }

    /**
     * Whether deferred work may start in an idle slice. Urgent work (a real
     * first use) always runs, budget or not. Idle prefetch starts only when
     * its known cost fits the remaining budget; unknown-cost work waits for
     * first use instead of risking a long client-thread stall.
     *
     * @param elapsedInSliceMs time already spent in this slice
     * @param budgetMs slice budget; &lt;= 0 or non-finite disables prefetch
     * @param estimatedTaskMs known cost of the next unit; must be finite, &gt; 0
     * @param urgent a caller is blocked on this work now
     */
    public static boolean fitsInSlice(double elapsedInSliceMs, double budgetMs,
                                      double estimatedTaskMs, boolean urgent) {
        if (urgent) return true;
        if (!Double.isFinite(elapsedInSliceMs) || elapsedInSliceMs < 0
                || !Double.isFinite(budgetMs) || budgetMs <= 0
                || !Double.isFinite(estimatedTaskMs) || estimatedTaskMs <= 0) {
            return false;
        }
        return elapsedInSliceMs + estimatedTaskMs <= budgetMs;
    }

    /** {@link #fitsInSlice} with the default {@link #DEFERRED_SLICE_BUDGET_MS}. */
    public static boolean fitsInSlice(double elapsedInSliceMs, double estimatedTaskMs,
                                      boolean urgent) {
        return fitsInSlice(elapsedInSliceMs, DEFERRED_SLICE_BUDGET_MS, estimatedTaskMs, urgent);
    }
}
