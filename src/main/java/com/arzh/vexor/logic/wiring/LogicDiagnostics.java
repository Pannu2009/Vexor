package com.arzh.vexor.logic.wiring;

/**
 * Immutable diagnostics snapshot for the logic wiring: one flat
 * record so a log line, a future command, or a test can read every
 * counter without touching live state.
 *
 * <p>Counter sources, honestly labelled:
 * <ul>
 *   <li>Core counters where the core exposes them
 *       (LogicCounters via each core's gate, TaskThrottle's
 *       evaluations/deferrals/exemptRuns, ObjectPool's
 *       created/reused/retained, RingQueue's size/capacity).</li>
 *   <li>Wiring counters where the core exposes none (EntityGrid has
 *       no put/remove/query counters, RingQueue does not count
 *       rejections, ObjectPool does not count checked-out objects);
 *       those are counted in LogicServices and named as such.</li>
 * </ul>
 */
public record LogicDiagnostics(
        // Feature state
        boolean masterEnabled,
        boolean entityGridTripped,
        boolean collisionTripped,
        boolean blockEntityTickTripped,
        boolean aiThrottleTripped,
        boolean deferredTripped,
        boolean scratchPoolTripped,
        long totalFailures,
        long totalSuppressedCalls,

        // EntityGrid shadow index (wiring-counted; core has size() only)
        int gridDimensions,
        long gridEntities,
        long gridJoins,
        long gridLeaves,
        long gridMoves,
        long gridResyncs,
        long gridQueriesServed,
        long gridQueriesRefused,
        long gridCoreAllowed,

        // CollisionBroadphase service
        long collisionCalls,
        long collisionPairsReturned,
        long collisionVerifyChecks,
        long collisionVerifyMismatches,
        long collisionCoreAllowed,

        // TickDistanceGate (block entities)
        boolean blockEntityTickGateEnabled,
        long blockEntityTickAllowed,
        long blockEntityTickSkipped,
        int blockEntityTracked,
        long blockEntityPruned,

        // TaskThrottle (AI tasks)
        boolean aiTaskThrottleEnabled,
        int aiTasksRegistered,
        long aiEvaluations,
        long aiDeferrals,
        long aiExemptRuns,

        // RingQueue deferred non-gameplay work (wiring-counted drops)
        int deferredQueued,
        int deferredCapacity,
        long deferredOffered,
        long deferredRunInline,
        long deferredDrained,
        long deferredTaskErrors,
        long deferredDroppedOnShutdown,

        // ObjectPool scratch lists
        long scratchCreated,
        long scratchReused,
        int scratchRetained,
        long scratchFreshAllocations,
        long scratchWrongThread,
        long scratchReleaseErrors,

        // Server ticks seen by the wiring
        long serverTicks) {

    /** One-line rendering for the periodic log / a future command. */
    public String render() {
        return "VEXOR logic diag"
                + " ticks=" + serverTicks
                + " master=" + masterEnabled
                + " failures=" + totalFailures
                + " suppressed=" + totalSuppressedCalls
                + " | grid dims=" + gridDimensions
                + " entities=" + gridEntities
                + " join=" + gridJoins + " leave=" + gridLeaves
                + " move=" + gridMoves + " resync=" + gridResyncs
                + " served=" + gridQueriesServed
                + " refused=" + gridQueriesRefused
                + (entityGridTripped ? " TRIPPED" : "")
                + " | collision calls=" + collisionCalls
                + " pairs=" + collisionPairsReturned
                + " verify=" + collisionVerifyChecks
                + "/" + collisionVerifyMismatches + "bad"
                + (collisionTripped ? " TRIPPED" : "")
                + " | beTick enabled=" + blockEntityTickGateEnabled
                + " allowed=" + blockEntityTickAllowed
                + " skipped=" + blockEntityTickSkipped
                + " tracked=" + blockEntityTracked
                + (blockEntityTickTripped ? " TRIPPED" : "")
                + " | aiThrottle enabled=" + aiTaskThrottleEnabled
                + " tasks=" + aiTasksRegistered
                + " eval=" + aiEvaluations
                + " deferred=" + aiDeferrals
                + " exempt=" + aiExemptRuns
                + (aiThrottleTripped ? " TRIPPED" : "")
                + " | queue " + deferredQueued + "/" + deferredCapacity
                + " offered=" + deferredOffered
                + " inline=" + deferredRunInline
                + " drained=" + deferredDrained
                + " taskErrors=" + deferredTaskErrors
                + (deferredTripped ? " TRIPPED" : "")
                + " | pool created=" + scratchCreated
                + " reused=" + scratchReused
                + " retained=" + scratchRetained
                + " fresh=" + scratchFreshAllocations
                + (scratchPoolTripped ? " TRIPPED" : "");
    }
}
