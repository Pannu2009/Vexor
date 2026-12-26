package com.arzh.vexor.logic.wiring;

/**
 * Lane 3 wiring switches for the pure logic cores
 * (EntityGrid, CollisionBroadphase, TickDistanceGate, ObjectPool,
 * RingQueue, TaskThrottle). Pure Java: no Minecraft types, so the
 * defaults and clamps are unit-testable without game jars.
 *
 * <p>Rule for every field: gameplay-identical, or default OFF.
 * <ul>
 *   <li>Shadow entity-grid maintenance, the collision service, the
 *       deferred non-gameplay queue and the scratch pool change no
 *       gameplay output, so they may default on.</li>
 *   <li>Serving entity-grid queries, the block-entity tick gate and
 *       the AI task throttle can change what the game does (or answer
 *       from stale positions), so they default OFF and only an
 *       explicit user/config opt-in turns them on. Quality presets
 *       must never write these fields (same rule as
 *       {@code HostConfig.throttle*} / SettingsBinding in the host
 *       layer); this class deliberately has no preset method.</li>
 * </ul>
 *
 * <p>Drop-in destination when promoted: {@code src/platform} (or a
 * common source root) beside the NeoForge event adapter. Until then
 * this file lives in {@code lanes/lane3} and nothing in {@code src}
 * references it.
 */
public final class LogicWiringConfig {

    /** Master switch. Off = every service answers the vanilla way. */
    public boolean masterEnabled = true;

    // --- EntityGrid: shadow maintenance vs. serving queries ---
    /** Maintain a per-dimension shadow index from join/leave/resync. */
    public boolean shadowEntityGrid = true;
    /**
     * Answer queries from the shadow index. Default OFF: join/leave
     * events do not report movement, so between resyncs positions can
     * be stale and a served answer could differ from a brute-force
     * scan. Serving additionally requires move tracking or a resync
     * on the same tick (enforced in LogicServices, not just here).
     */
    public boolean serveEntityGridQueries = false;
    /**
     * Update the shadow index on every entity tick. Default OFF:
     * one hash remove+put per entity per tick can cost as much as
     * the queries it accelerates; enable only with measurements.
     */
    public boolean entityMoveTracking = false;
    /** Ticks between full shadow-index resyncs. 200 = 10 s at 20 tps. */
    public int gridResyncIntervalTicks = 200;

    // --- CollisionBroadphase service (identical pair set) ---
    public boolean collisionService = true;
    /**
     * Debug sampling: brute-force-check every Nth collision call and
     * trip the feature (fail-open to brute force) on any mismatch.
     * 0 = off. Suggested while testing: 64.
     */
    public int collisionVerifyEvery = 0;

    // --- TickDistanceGate: gameplay-changing, opt-in ---
    /** Maps to existing config key {@code throttle.block_entity_ticks}. */
    public boolean blockEntityTickGate = false;
    /** 64 blocks = 4 chunks; beyond this a block entity may skip. */
    public double blockEntityTickMaxDistance = 64.0;
    /** Every block entity still ticks at least once per this many ticks. */
    public int blockEntityMaxSkipIntervalTicks = 20;

    // --- TaskThrottle: gameplay-changing, opt-in ---
    /**
     * NOT the existing {@code throttle.entity_ticks} key: that one
     * belongs to the entity tick/render skip settings. This needs its
     * own key (proposed {@code logic.ai_task_throttle}) so the two
     * throttles cannot be confused or enabled together by accident.
     */
    public boolean aiTaskThrottle = false;
    /** Matches the core's own derived default (see TaskThrottle). */
    public int aiTaskBudgetPerTick = 256;

    // --- RingQueue deferred work: non-gameplay tasks only ---
    /**
     * Deferring work changes its timing, so this queue is restricted
     * by contract to work whose timing is invisible (diagnostics
     * flush, bookkeeping). Gameplay work must not be offered here;
     * if the queue is full or disabled the task runs inline at once,
     * which is the un-deferred behaviour.
     */
    public boolean deferredQueue = true;
    /** Power of two (RingQueue requirement); sanitise() rounds up. */
    public int deferredQueueCapacity = 1024;
    /** Max deferred tasks drained per server tick. */
    public int deferredDrainPerTick = 64;

    // --- ObjectPool scratch lists (server thread only) ---
    public boolean scratchPool = true;
    public int scratchPoolMaxRetained = 64;

    /** Periodic diagnostics log interval in ticks; 0 = off. */
    public int diagnosticsLogIntervalTicks = 0;

    public static LogicWiringConfig defaults() {
        LogicWiringConfig config = new LogicWiringConfig();
        config.sanitise();
        return config;
    }

    /** Clamp everything after a load; never throws. */
    public void sanitise() {
        gridResyncIntervalTicks = clamp(gridResyncIntervalTicks, 1, 72_000);
        collisionVerifyEvery = clamp(collisionVerifyEvery, 0, 1_000_000);
        if (Double.isNaN(blockEntityTickMaxDistance)
                || blockEntityTickMaxDistance < 0.0) {
            blockEntityTickMaxDistance = 64.0;
        }
        blockEntityTickMaxDistance =
                Math.min(blockEntityTickMaxDistance, 512.0);
        blockEntityMaxSkipIntervalTicks =
                clamp(blockEntityMaxSkipIntervalTicks, 1, 200);
        aiTaskBudgetPerTick = clamp(aiTaskBudgetPerTick, 1, 65_536);
        deferredQueueCapacity = nextPowerOfTwo(
                clamp(deferredQueueCapacity, 16, 65_536));
        deferredDrainPerTick = clamp(deferredDrainPerTick, 1, 4_096);
        scratchPoolMaxRetained = clamp(scratchPoolMaxRetained, 0, 4_096);
        diagnosticsLogIntervalTicks =
                clamp(diagnosticsLogIntervalTicks, 0, 72_000);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int nextPowerOfTwo(int value) {
        int result = 1;
        while (result < value) {
            result <<= 1;
        }
        return result;
    }
}
