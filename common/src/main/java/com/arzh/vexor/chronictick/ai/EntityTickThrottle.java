package com.arzh.vexor.chronictick.ai;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Decides how often a distant or idle entity really needs its full tick
 * (AI, pathing, sensing), so far-away mobs cost a fraction of nearby ones.
 *
 * <p>Two layers:
 * <ul>
 *   <li><b>Pure policy</b> — {@link #intervalFor(double, Activity)} maps
 *       squared distance to the nearest relevant player plus an activity
 *       level to a tick interval: every tick nearby, every 2/4/8 ticks
 *       further out, stretched further when idle, collapsed to 1 when the
 *       entity is in combat or otherwise critical.</li>
 *   <li><b>Due-time scheduler</b> — {@link #shouldTick} remembers each
 *       entity's next due tick. First sightings are phase-staggered by a
 *       hash of the entity id, so a hundred mobs on an 8-tick interval do
 *       not all land on the same tick. An optional per-tick grant budget
 *       defers excess throttled (interval > 1) work by one tick instead of
 *       spiking; deferred entities bypass the budget next tick, so the
 *       budget is a soft cap that can never starve anyone.
 *       {@link #wake} forces an entity due immediately (damage, interaction,
 *       a player stepping close).</li>
 * </ul>
 *
 * <p>Skipped ticks are never "caught up" in a burst: after a long absence an
 * entity ticks once and reschedules from now. Callers that need movement
 * continuity should scale by the interval they were granted, which
 * {@link #intervalFor} also reports.
 *
 * <p>Not thread-safe; confine to the tick thread.
 */
public final class EntityTickThrottle {

    /** How much the entity currently matters, as judged by the host. */
    public enum Activity {
        /** Must tick every tick: boss fight, ridden, mid-interaction. */
        CRITICAL,
        /** Fighting or fleeing: near-full rate regardless of distance. */
        COMBAT,
        /** Moving, pathing or otherwise busy: normal distance bands. */
        ACTIVE,
        /** Standing around with nothing to do: double the band interval. */
        IDLE,
        /** Asleep/frozen/inert: slowest rate the config allows. */
        DORMANT
    }

    /**
     * Distance bands (squared, to avoid square roots on the hot path) and
     * their base intervals. Distances must be positive and ascending;
     * intervals at least 1. {@code maxGrantsPerTick <= 0} means no budget.
     */
    public record Config(double nearDistSq, double midDistSq, double farDistSq,
                         int nearInterval, int midInterval, int farInterval,
                         int beyondInterval, int maxInterval, int maxGrantsPerTick) {

        public Config {
            if (!(nearDistSq > 0.0) || !(midDistSq > nearDistSq) || !(farDistSq > midDistSq)) {
                throw new IllegalArgumentException(
                        "distance bands must be positive and ascending: "
                                + nearDistSq + ", " + midDistSq + ", " + farDistSq);
            }
            if (nearInterval < 1 || midInterval < 1 || farInterval < 1
                    || beyondInterval < 1 || maxInterval < 1) {
                throw new IllegalArgumentException("intervals must be >= 1");
            }
        }

        /** 16/32/64-block bands ticking every 1/2/4/8 ticks, capped at 20. */
        public static Config defaults() {
            return new Config(16.0 * 16.0, 32.0 * 32.0, 64.0 * 64.0,
                    1, 2, 4, 8, 20, 0);
        }
    }

    /** Cumulative counters since construction. */
    public record Stats(long granted, long skipped, long deferredByBudget, long wakes) {
    }

    private static final class Slot {
        long nextDueTick;
        long lastSeenTick;
        boolean deferred;

        Slot(long nextDueTick, long lastSeenTick) {
            this.nextDueTick = nextDueTick;
            this.lastSeenTick = lastSeenTick;
        }
    }

    private final Config config;
    private final Map<Long, Slot> slots = new HashMap<>();
    private long budgetTick = Long.MIN_VALUE;
    private int grantsThisTick;

    private long granted;
    private long skipped;
    private long deferredByBudget;
    private long wakes;

    public EntityTickThrottle() {
        this(Config.defaults());
    }

    public EntityTickThrottle(Config config) {
        if (config == null) {
            throw new NullPointerException("config");
        }
        this.config = config;
    }

    // ------------------------------------------------------------- pure policy

    /**
     * Tick interval for an entity at {@code distSq} from the nearest
     * relevant player. 1 means "tick every tick".
     */
    public int intervalFor(double distSq, Activity activity) {
        if (activity == null) {
            throw new NullPointerException("activity");
        }
        if (Double.isNaN(distSq) || distSq < 0.0) {
            throw new IllegalArgumentException("distSq must be >= 0: " + distSq);
        }
        if (activity == Activity.CRITICAL) {
            return 1;
        }
        int base;
        if (distSq <= config.nearDistSq()) {
            base = config.nearInterval();
        } else if (distSq <= config.midDistSq()) {
            base = config.midInterval();
        } else if (distSq <= config.farDistSq()) {
            base = config.farInterval();
        } else {
            base = config.beyondInterval();
        }
        int interval = switch (activity) {
            case CRITICAL -> 1; // handled above; kept for exhaustiveness
            case COMBAT -> Math.min(base, 2);
            case ACTIVE -> base;
            case IDLE -> base * 2;
            case DORMANT -> config.maxInterval();
        };
        return Math.max(1, Math.min(interval, config.maxInterval()));
    }

    /**
     * Deterministic phase in {@code [0, interval)} for an entity id, used to
     * spread first-sighting due ticks evenly across the interval.
     */
    public static int phaseFor(long entityId, int interval) {
        if (interval < 1) {
            throw new IllegalArgumentException("interval must be >= 1: " + interval);
        }
        if (interval == 1) {
            return 0;
        }
        // SplitMix64-style finaliser: cheap, well spread for sequential ids.
        long z = entityId + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return (int) Math.floorMod(z, (long) interval);
    }

    // --------------------------------------------------------------- scheduler

    /**
     * Asks whether {@code entityId} may run its full tick at {@code tick}.
     * Call once per entity per tick; a true answer reschedules the entity
     * one current interval ahead.
     */
    public boolean shouldTick(long entityId, long tick, double distSq, Activity activity) {
        int interval = intervalFor(distSq, activity);
        Slot slot = slots.get(entityId);
        if (slot == null) {
            // First sighting: stagger, except entities that must run now.
            int phase = (interval == 1) ? 0 : phaseFor(entityId, interval);
            slot = new Slot(tick + phase, tick);
            slots.put(entityId, slot);
        }
        slot.lastSeenTick = tick;

        if (tick < slot.nextDueTick && activity != Activity.CRITICAL) {
            skipped++;
            return false;
        }
        if (activity != Activity.CRITICAL && interval > 1 && !slot.deferred
                && budgetExhausted(tick)) {
            slot.deferred = true;
            slot.nextDueTick = tick + 1L;
            deferredByBudget++;
            skipped++;
            return false;
        }
        if (tick != budgetTick) {
            budgetTick = tick;
            grantsThisTick = 0;
        }
        grantsThisTick++;
        granted++;
        slot.deferred = false;
        slot.nextDueTick = tick + interval;
        return true;
    }

    private boolean budgetExhausted(long tick) {
        if (config.maxGrantsPerTick() <= 0) {
            return false;
        }
        return tick == budgetTick && grantsThisTick >= config.maxGrantsPerTick();
    }

    /** Makes the entity due at {@code tick} at the latest (damage, interaction). */
    public void wake(long entityId, long tick) {
        Slot slot = slots.get(entityId);
        if (slot == null) {
            slots.put(entityId, new Slot(tick, tick));
        } else if (slot.nextDueTick > tick) {
            slot.nextDueTick = tick;
        }
        wakes++;
    }

    /** Forgets an entity (it died or unloaded). Returns true if it was tracked. */
    public boolean forget(long entityId) {
        return slots.remove(entityId) != null;
    }

    /**
     * Drops entities not seen since {@code tick - maxAgeTicks}, bounding the
     * scheduler's memory when hosts forget to call {@link #forget}.
     * Returns how many were dropped.
     */
    public int pruneStale(long tick, long maxAgeTicks) {
        long cutoff = tick - maxAgeTicks;
        int dropped = 0;
        Iterator<Map.Entry<Long, Slot>> it = slots.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().lastSeenTick < cutoff) {
                it.remove();
                dropped++;
            }
        }
        return dropped;
    }

    /** Ticks until the entity is next due (0 if due now or untracked). */
    public long ticksUntilDue(long entityId, long tick) {
        Slot slot = slots.get(entityId);
        return slot == null ? 0L : Math.max(0L, slot.nextDueTick - tick);
    }

    public int trackedEntities() {
        return slots.size();
    }

    public Stats stats() {
        return new Stats(granted, skipped, deferredByBudget, wakes);
    }
}
