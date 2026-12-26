package com.arzh.vexor.logic.wiring;

import com.arzh.vexor.logic.CollisionBroadphase;
import com.arzh.vexor.logic.EntityGrid;
import com.arzh.vexor.logic.ObjectPool;
import com.arzh.vexor.logic.RingQueue;
import com.arzh.vexor.logic.TaskThrottle;
import com.arzh.vexor.logic.TickDistanceGate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Service layer over the pure logic cores. This is the part the
 * NeoForge event adapter (NeoForgeLogicEvents) feeds, and the part
 * any future vanilla-interception mixin would call. It contains no
 * Minecraft types: dimension and position keys are opaque values
 * supplied by the adapter, so every behaviour here is unit-testable
 * with no game jars.
 *
 * <p>Honest scope: these services do not, by themselves, change any
 * vanilla code path. NeoForge events can maintain the shadow index
 * and drain the queue, but no event replaces vanilla's own entity
 * queries, collision search, block-entity tick loop, or AI goal
 * evaluation. Until a separately reviewed interception exists, the
 * live effects are: shadow-index maintenance + diagnostics, the
 * deferred non-gameplay queue, and services available to VEXOR's
 * own callers. See lanes/lane3/REPORT.md.
 *
 * <p>Fail-open contract: every public method returns the
 * unoptimised answer on disable, trip, or exception —
 * tick ({@code true}), run the task ({@code true}), run inline,
 * allocate fresh, or {@link Optional#empty()} meaning "caller must
 * do the brute-force/vanilla query". Nothing throws into the game
 * loop. Server-thread only (the cores are single-threaded); the
 * scratch pool additionally refuses off-thread borrows.
 */
public final class LogicServices {

    /** One entity's identity + position, supplied by the adapter. */
    public record EntitySnapshot(long id, double x, double y, double z) { }

    /** Block-entity identity: opaque position key + its chunk key. */
    private record BlockEntityKey(String dimension, long positionKey,
                                  long chunkKey) { }

    /**
     * Hard cap on tracked block entities. Past it the map is cleared
     * (every block entity then ticks, the vanilla answer) rather
     * than growing without bound if unload events are missed.
     * 65536 entries is far above a loaded-area block-entity count
     * for one server; the cap is a leak fence, not a tuning knob.
     */
    static final int MAX_TRACKED_BLOCK_ENTITIES = 65_536;

    private final LogicWiringConfig config;
    private final Consumer<String> logSink;

    private final FeatureLatch gridLatch;
    private final FeatureLatch collisionLatch;
    private final FeatureLatch blockEntityLatch;
    private final FeatureLatch aiLatch;
    private final FeatureLatch deferredLatch;
    private final FeatureLatch scratchLatch;

    // EntityGrid shadow index, one grid per dimension key.
    private final Map<String, EntityGrid> grids = new HashMap<>();
    private final Map<String, Long> gridLastResyncTick = new HashMap<>();
    private long gridJoins, gridLeaves, gridMoves, gridResyncs;
    private long gridQueriesServed, gridQueriesRefused;

    // CollisionBroadphase service.
    private final CollisionBroadphase broadphase = new CollisionBroadphase();
    private long collisionCalls, collisionPairsReturned;
    private long collisionVerifyChecks, collisionVerifyMismatches;

    // TickDistanceGate + last-tick bookkeeping per block entity.
    private final TickDistanceGate blockEntityGate;
    private final Map<BlockEntityKey, Long> blockEntityLastTick =
            new HashMap<>();
    private long blockEntityPruned;

    // TaskThrottle.
    private final TaskThrottle aiThrottle;

    // RingQueue deferred non-gameplay work.
    private final RingQueue<Runnable> deferredQueue;
    private long deferredOffered, deferredRunInline, deferredDrained;
    private long deferredTaskErrors, deferredDroppedOnShutdown;

    // ObjectPool scratch lists.
    private final ObjectPool<ArrayList<Long>> scratchPool;
    private Thread scratchOwnerThread;
    private long scratchFreshAllocations, scratchWrongThread;
    private long scratchReleaseErrors;

    private long serverTicks;

    public LogicServices(LogicWiringConfig config,
                         Consumer<String> logSink) {
        this.config = Objects.requireNonNull(config, "config");
        this.config.sanitise();
        this.logSink = logSink != null ? logSink : message -> { };
        this.gridLatch = new FeatureLatch("entity-grid", this.logSink);
        this.collisionLatch = new FeatureLatch("collision", this.logSink);
        this.blockEntityLatch =
                new FeatureLatch("block-entity-tick", this.logSink);
        this.aiLatch = new FeatureLatch("ai-task-throttle", this.logSink);
        this.deferredLatch = new FeatureLatch("deferred-queue", this.logSink);
        this.scratchLatch = new FeatureLatch("scratch-pool", this.logSink);

        this.broadphase.gate().setEnabled(config.collisionService);
        this.blockEntityGate = new TickDistanceGate(
                config.blockEntityTickMaxDistance,
                config.blockEntityMaxSkipIntervalTicks);
        this.blockEntityGate.setEnabled(config.blockEntityTickGate);
        this.aiThrottle = new TaskThrottle(config.aiTaskBudgetPerTick);
        this.aiThrottle.setEnabled(config.aiTaskThrottle);
        this.deferredQueue = new RingQueue<>(config.deferredQueueCapacity,
                RingQueue.Overflow.REJECT_NEW);
        this.scratchPool = new ObjectPool<>(ArrayList::new,
                ArrayList::clear, config.scratchPoolMaxRetained);
    }

    public LogicWiringConfig config() {
        return config;
    }

    /**
     * Re-apply config switches to the cores after a config reload.
     * Turning a throttle on here is the explicit opt-in path; the
     * caller must only pass user-set values, never preset values.
     */
    public void applyConfig() {
        config.sanitise();
        broadphase.gate().setEnabled(config.collisionService);
        blockEntityGate.setEnabled(config.blockEntityTickGate);
        aiThrottle.setEnabled(config.aiTaskThrottle);
        if (!config.blockEntityTickGate) {
            blockEntityLastTick.clear();
        }
    }

    // ---------------------------------------------------------------
    // EntityGrid shadow index
    // ---------------------------------------------------------------

    public void onEntityJoin(String dimension, long id,
                             double x, double y, double z) {
        if (!shadowActive()) {
            return;
        }
        try {
            gridFor(dimension).put(id, x, y, z);
            gridJoins++;
        } catch (Throwable t) {
            gridLatch.recordFailure(t);
        }
    }

    public void onEntityLeave(String dimension, long id) {
        if (!shadowActive()) {
            return;
        }
        try {
            EntityGrid grid = grids.get(dimension);
            if (grid != null && grid.remove(id)) {
                gridLeaves++;
            }
        } catch (Throwable t) {
            gridLatch.recordFailure(t);
        }
    }

    /** Move update; only fed when entityMoveTracking is enabled. */
    public void onEntityMoved(String dimension, long id,
                              double x, double y, double z) {
        if (!shadowActive() || !config.entityMoveTracking) {
            return;
        }
        try {
            gridFor(dimension).put(id, x, y, z);
            gridMoves++;
        } catch (Throwable t) {
            gridLatch.recordFailure(t);
        }
    }

    /**
     * Replace one dimension's shadow index from a full entity scan.
     * This is the movement-correction mechanism when move tracking
     * is off, and the proof point before query serving is trusted.
     */
    public void resyncDimension(String dimension,
                                Iterable<EntitySnapshot> entities,
                                long tick) {
        if (!shadowActive()) {
            return;
        }
        try {
            EntityGrid fresh = new EntityGrid();
            for (EntitySnapshot entity : entities) {
                fresh.put(entity.id(), entity.x(), entity.y(), entity.z());
            }
            grids.put(dimension, fresh);
            gridLastResyncTick.put(dimension, tick);
            gridResyncs++;
        } catch (Throwable t) {
            gridLatch.recordFailure(t);
        }
    }

    /**
     * Box query against the shadow index.
     *
     * @return the exact brute-force id set, or empty if serving is
     *         disabled, untrusted, or tripped — empty means the
     *         caller MUST fall back to the vanilla/brute-force
     *         query, never that no entities matched.
     */
    public Optional<List<Long>> queryBox(String dimension,
                                         double minX, double minY, double minZ,
                                         double maxX, double maxY, double maxZ,
                                         long tick) {
        if (!config.masterEnabled || !config.serveEntityGridQueries
                || !gridLatch.active()) {
            gridQueriesRefused++;
            return Optional.empty();
        }
        EntityGrid grid = grids.get(dimension);
        if (grid == null || !positionsTrusted(dimension, tick)) {
            gridQueriesRefused++;
            return Optional.empty();
        }
        try {
            List<Long> result =
                    grid.queryBox(minX, minY, minZ, maxX, maxY, maxZ);
            gridQueriesServed++;
            return Optional.of(result);
        } catch (Throwable t) {
            gridLatch.recordFailure(t);
            gridQueriesRefused++;
            return Optional.empty();
        }
    }

    /**
     * Positions are trusted only if moves are tracked every tick,
     * or a full resync happened on this very tick. Anything else can
     * answer from stale positions, which would not be
     * gameplay-identical, so serving refuses instead.
     */
    private boolean positionsTrusted(String dimension, long tick) {
        if (config.entityMoveTracking) {
            return gridLastResyncTick.containsKey(dimension);
        }
        Long lastResync = gridLastResyncTick.get(dimension);
        return lastResync != null && lastResync == tick;
    }

    private boolean shadowActive() {
        return config.masterEnabled && config.shadowEntityGrid
                && gridLatch.active();
    }

    private EntityGrid gridFor(String dimension) {
        return grids.computeIfAbsent(dimension, key -> new EntityGrid());
    }

    // ---------------------------------------------------------------
    // CollisionBroadphase service
    // ---------------------------------------------------------------

    /**
     * Overlapping pairs for the given closed AABBs. Identical set to
     * brute force in every state: enabled (sweep-and-prune), disabled
     * (core's own brute force), or tripped (wiring brute force).
     */
    public List<CollisionBroadphase.Pair> collisionPairs(
            List<CollisionBroadphase.Aabb> boxes) {
        Objects.requireNonNull(boxes, "boxes");
        collisionCalls++;
        if (!config.masterEnabled || !collisionLatch.active()) {
            return bruteForcePairs(boxes);
        }
        try {
            List<CollisionBroadphase.Pair> result =
                    broadphase.overlappingPairs(boxes);
            if (config.collisionVerifyEvery > 0
                    && collisionCalls % config.collisionVerifyEvery == 0) {
                collisionVerifyChecks++;
                List<CollisionBroadphase.Pair> expected =
                        bruteForcePairs(boxes);
                if (!samePairSet(result, expected)) {
                    collisionVerifyMismatches++;
                    collisionLatch.recordFailure(new IllegalStateException(
                            "broadphase/brute-force mismatch: "
                                    + result.size() + " vs "
                                    + expected.size()));
                    return expected;
                }
            }
            collisionPairsReturned += result.size();
            return result;
        } catch (Throwable t) {
            collisionLatch.recordFailure(t);
            return bruteForcePairs(boxes);
        }
    }

    private List<CollisionBroadphase.Pair> bruteForcePairs(
            List<CollisionBroadphase.Aabb> boxes) {
        List<CollisionBroadphase.Pair> out = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            for (int j = i + 1; j < boxes.size(); j++) {
                if (overlaps(boxes.get(i), boxes.get(j))) {
                    out.add(new CollisionBroadphase.Pair(i, j));
                }
            }
        }
        collisionPairsReturned += out.size();
        return out;
    }

    private static boolean overlaps(CollisionBroadphase.Aabb a,
                                    CollisionBroadphase.Aabb b) {
        return a.minX() <= b.maxX() && b.minX() <= a.maxX()
                && a.minY() <= b.maxY() && b.minY() <= a.maxY()
                && a.minZ() <= b.maxZ() && b.minZ() <= a.maxZ();
    }

    private static boolean samePairSet(
            List<CollisionBroadphase.Pair> a,
            List<CollisionBroadphase.Pair> b) {
        Set<CollisionBroadphase.Pair> setA = new HashSet<>(a);
        return setA.size() == a.size() && setA.equals(new HashSet<>(b));
    }

    // ---------------------------------------------------------------
    // TickDistanceGate (block entities) — default OFF
    // ---------------------------------------------------------------

    /**
     * Should this block entity tick now? Disabled, tripped, or
     * unknown state always answers {@code true} (vanilla). Only an
     * explicit opt-in lets far block entities skip, and the core
     * still guarantees a tick at least once per max-skip interval.
     *
     * @param positionKey opaque per-block-entity key from the adapter
     * @param chunkKey    opaque chunk key, for unload pruning
     * @param nearestPlayerDistanceSquared squared distance to the
     *        nearest player, or {@link Double#MAX_VALUE} if none
     */
    public boolean shouldTickBlockEntity(String dimension, long positionKey,
                                         long chunkKey,
                                         double nearestPlayerDistanceSquared,
                                         long tick) {
        if (!config.masterEnabled || !config.blockEntityTickGate
                || !blockEntityLatch.active()) {
            return true;
        }
        try {
            BlockEntityKey key =
                    new BlockEntityKey(dimension, positionKey, chunkKey);
            Long lastTick = blockEntityLastTick.get(key);
            int ticksSince = lastTick == null
                    ? Integer.MAX_VALUE
                    : (int) Math.min(Integer.MAX_VALUE, tick - lastTick);
            boolean tickNow = blockEntityGate.shouldTick(
                    nearestPlayerDistanceSquared, ticksSince);
            if (tickNow) {
                if (blockEntityLastTick.size()
                        >= MAX_TRACKED_BLOCK_ENTITIES
                        && !blockEntityLastTick.containsKey(key)) {
                    // Leak fence: clear rather than grow; cleared
                    // entries read as "unknown" and tick (vanilla).
                    blockEntityPruned += blockEntityLastTick.size();
                    blockEntityLastTick.clear();
                }
                blockEntityLastTick.put(key, tick);
            }
            return tickNow;
        } catch (Throwable t) {
            blockEntityLatch.recordFailure(t);
            return true;
        }
    }

    /** Drop tracked block entities in one chunk (chunk unload). */
    public void onChunkUnload(String dimension, long chunkKey) {
        try {
            Iterator<BlockEntityKey> it =
                    blockEntityLastTick.keySet().iterator();
            while (it.hasNext()) {
                BlockEntityKey key = it.next();
                if (key.dimension().equals(dimension)
                        && key.chunkKey() == chunkKey) {
                    it.remove();
                    blockEntityPruned++;
                }
            }
        } catch (Throwable t) {
            blockEntityLatch.recordFailure(t);
        }
    }

    // ---------------------------------------------------------------
    // TaskThrottle (AI tasks) — default OFF
    // ---------------------------------------------------------------

    public void registerAiTask(long taskId, int periodTicks, boolean exempt) {
        try {
            aiThrottle.register(taskId, periodTicks, exempt);
        } catch (Throwable t) {
            aiLatch.recordFailure(t);
        }
    }

    public void unregisterAiTask(long taskId) {
        try {
            aiThrottle.unregister(taskId);
        } catch (Throwable t) {
            aiLatch.recordFailure(t);
        }
    }

    /**
     * Is this AI task due? Disabled, tripped, or unknown task always
     * answers {@code true} (vanilla: evaluate every tick).
     */
    public boolean aiTaskDue(long taskId, long tick) {
        if (!config.masterEnabled || !config.aiTaskThrottle
                || !aiLatch.active()) {
            return true;
        }
        try {
            return aiThrottle.due(taskId, tick);
        } catch (Throwable t) {
            aiLatch.recordFailure(t);
            return true;
        }
    }

    // ---------------------------------------------------------------
    // RingQueue deferred non-gameplay work
    // ---------------------------------------------------------------

    /**
     * Offer invisible-timing work (diagnostics, bookkeeping) to run
     * on a later server tick. Full queue, disabled, or tripped runs
     * the task inline immediately — the un-deferred behaviour.
     * Gameplay work must not be offered here.
     */
    public void deferNonGameplay(Runnable task) {
        Objects.requireNonNull(task, "task");
        deferredOffered++;
        if (!config.masterEnabled || !config.deferredQueue
                || !deferredLatch.active()) {
            runInline(task);
            return;
        }
        try {
            if (!deferredQueue.offer(task)) {
                runInline(task);
            }
        } catch (Throwable t) {
            deferredLatch.recordFailure(t);
            runInline(task);
        }
    }

    private void runInline(Runnable task) {
        deferredRunInline++;
        try {
            task.run();
        } catch (Throwable t) {
            // A failing task is counted, never propagated, and does
            // not trip the queue: the queue itself did not fail.
            deferredTaskErrors++;
        }
    }

    /** Drain up to the per-tick budget; called on server tick. */
    public int drainDeferred() {
        int drained = 0;
        try {
            while (drained < config.deferredDrainPerTick) {
                Runnable task = deferredQueue.poll();
                if (task == null) {
                    break;
                }
                drained++;
                deferredDrained++;
                try {
                    task.run();
                } catch (Throwable t) {
                    deferredTaskErrors++;
                }
            }
        } catch (Throwable t) {
            deferredLatch.recordFailure(t);
        }
        return drained;
    }

    // ---------------------------------------------------------------
    // ObjectPool scratch lists
    // ---------------------------------------------------------------

    /** A borrowed scratch list; close returns it to the pool. */
    public final class ScratchLease implements AutoCloseable {
        private ArrayList<Long> list;
        private final boolean pooled;

        private ScratchLease(ArrayList<Long> list, boolean pooled) {
            this.list = list;
            this.pooled = pooled;
        }

        public ArrayList<Long> list() {
            return list;
        }

        @Override
        public void close() {
            if (list == null) {
                return; // double close is a no-op, never a throw
            }
            ArrayList<Long> toRelease = list;
            list = null;
            if (!pooled) {
                toRelease.clear();
                return;
            }
            try {
                scratchPool.release(toRelease);
            } catch (Throwable t) {
                // Double-release/foreign-object rejection from the
                // core lands here: count it, drop the list for GC,
                // never throw into the game loop.
                scratchReleaseErrors++;
            }
        }
    }

    /**
     * Borrow a cleared scratch list. Disabled, tripped, or called
     * off the owning (server) thread allocates fresh — same result,
     * just no reuse. The pool is not thread-safe, so off-thread
     * borrows never touch it.
     */
    public ScratchLease borrowScratchList() {
        if (!config.masterEnabled || !config.scratchPool
                || !scratchLatch.active()) {
            scratchFreshAllocations++;
            return new ScratchLease(new ArrayList<>(), false);
        }
        Thread current = Thread.currentThread();
        if (scratchOwnerThread == null) {
            scratchOwnerThread = current;
        } else if (scratchOwnerThread != current) {
            scratchWrongThread++;
            scratchFreshAllocations++;
            return new ScratchLease(new ArrayList<>(), false);
        }
        try {
            return new ScratchLease(scratchPool.borrow(), true);
        } catch (Throwable t) {
            scratchLatch.recordFailure(t);
            scratchFreshAllocations++;
            return new ScratchLease(new ArrayList<>(), false);
        }
    }

    // ---------------------------------------------------------------
    // Lifecycle + diagnostics
    // ---------------------------------------------------------------

    /** Per-server-tick housekeeping: drain queue, periodic diag log. */
    public void onServerTick(long tick) {
        serverTicks++;
        drainDeferred();
        int interval = config.diagnosticsLogIntervalTicks;
        if (interval > 0 && tick > 0 && tick % interval == 0) {
            try {
                logSink.accept(diagnostics().render());
            } catch (Throwable ignored) {
                // Diagnostics must never break the tick.
            }
        }
    }

    /** One dimension unloaded: drop its grid and tracked entries. */
    public void onDimensionUnload(String dimension) {
        grids.remove(dimension);
        gridLastResyncTick.remove(dimension);
        blockEntityLastTick.keySet()
                .removeIf(key -> key.dimension().equals(dimension));
    }

    /**
     * Server stopping: clear all per-world state and reset latches
     * so the next world starts clean. Queued deferred tasks are
     * dropped and counted — safe only because the queue contract is
     * non-gameplay work.
     */
    public void shutdown() {
        while (deferredQueue.poll() != null) {
            deferredDroppedOnShutdown++;
        }
        grids.clear();
        gridLastResyncTick.clear();
        blockEntityLastTick.clear();
        gridLatch.reset();
        collisionLatch.reset();
        blockEntityLatch.reset();
        aiLatch.reset();
        deferredLatch.reset();
        scratchLatch.reset();
        scratchOwnerThread = null;
    }

    public LogicDiagnostics diagnostics() {
        long gridEntities = 0;
        long gridCoreAllowed = 0;
        for (EntityGrid grid : grids.values()) {
            gridEntities += grid.size();
            gridCoreAllowed += grid.gate().counters().snapshot().allowed();
        }
        var beCounters = blockEntityGate.gate().counters().snapshot();
        long failures = gridLatch.failures() + collisionLatch.failures()
                + blockEntityLatch.failures() + aiLatch.failures()
                + deferredLatch.failures() + scratchLatch.failures();
        long suppressed = gridLatch.suppressedCalls()
                + collisionLatch.suppressedCalls()
                + blockEntityLatch.suppressedCalls()
                + aiLatch.suppressedCalls()
                + deferredLatch.suppressedCalls()
                + scratchLatch.suppressedCalls();
        return new LogicDiagnostics(
                config.masterEnabled,
                gridLatch.tripped(), collisionLatch.tripped(),
                blockEntityLatch.tripped(), aiLatch.tripped(),
                deferredLatch.tripped(), scratchLatch.tripped(),
                failures, suppressed,
                grids.size(), gridEntities, gridJoins, gridLeaves,
                gridMoves, gridResyncs, gridQueriesServed,
                gridQueriesRefused, gridCoreAllowed,
                collisionCalls, collisionPairsReturned,
                collisionVerifyChecks, collisionVerifyMismatches,
                broadphase.gate().counters().snapshot().allowed(),
                config.blockEntityTickGate, beCounters.allowed(),
                beCounters.skipped(), blockEntityLastTick.size(),
                blockEntityPruned,
                config.aiTaskThrottle, aiThrottle.registeredTasks(),
                aiThrottle.evaluations(), aiThrottle.deferrals(),
                aiThrottle.exemptRuns(),
                deferredQueue.size(), deferredQueue.capacity(),
                deferredOffered, deferredRunInline, deferredDrained,
                deferredTaskErrors, deferredDroppedOnShutdown,
                scratchPool.createdCount(), scratchPool.reusedCount(),
                scratchPool.retainedCount(), scratchFreshAllocations,
                scratchWrongThread, scratchReleaseErrors,
                serverTicks);
    }
}
