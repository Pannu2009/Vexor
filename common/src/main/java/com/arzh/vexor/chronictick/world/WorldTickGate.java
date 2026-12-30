package com.arzh.vexor.chronictick.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * World tick scheduling decisions (spec 4.1).
 *
 * Rule: a unit of unconditional per-tick work may be skipped or deferred
 * only when the caller can prove it has no observable effect this tick.
 * Every doubt resolves to "do the work". Freeze/step behaviour mirrors
 * the observable contract of a tick-freeze command: while frozen nothing
 * advances except explicitly stepped ticks.
 */
public final class WorldTickGate {

    /** Kinds of recurring world work this gate reasons about. */
    public enum Work {
        BLOCK_UPDATES, SCHEDULED_TICKS, FLUID_TICKS, RANDOM_TICKS,
        WEATHER, TIME_OF_DAY, SLEEP_CHECK, BLOCK_ENTITIES, ENTITIES
    }

    /**
     * Proof bundle supplied by the caller for one unit of work.
     * All four must hold before skipping is even considered.
     */
    public record Proof(boolean noListeners,
                        boolean noPendingChanges,
                        boolean nothingReadsStateBeforeNextTick,
                        boolean noForcedChunkInvolved) {
        public boolean complete() {
            return noListeners && noPendingChanges
                    && nothingReadsStateBeforeNextTick && noForcedChunkInvolved;
        }
        public static Proof none() { return new Proof(false, false, false, false); }
        public static Proof full() { return new Proof(true, true, true, true); }
    }

    private final WorldConfig config;
    private boolean frozen;
    private int steppedTicksRemaining;
    private long tick;

    public WorldTickGate(WorldConfig config) {
        this.config = config == null ? new WorldConfig() : config;
    }

    public long tick() { return tick; }
    public boolean frozen() { return frozen && steppedTicksRemaining == 0; }

    public void freeze() { frozen = true; }
    public void unfreeze() { frozen = false; steppedTicksRemaining = 0; }
    /** Allow exactly n ticks to run while frozen; n <= 0 is a no-op. */
    public void step(int n) { if (n > 0) steppedTicksRemaining += n; }

    /**
     * Advance the clock by one tick if allowed.
     * @return true when this tick should actually run.
     */
    public boolean advance() {
        if (frozen) {
            if (steppedTicksRemaining == 0) return false;
            steppedTicksRemaining--;
        }
        tick++;
        return true;
    }

    /**
     * Decide whether one unit of work runs this tick.
     * Skipping requires: lane active, not a forced/sleep-critical unit,
     * and a complete proof. Otherwise the work runs (spec: when in
     * doubt, do the work).
     */
    public boolean shouldRun(Work work, Proof proof) {
        if (frozen()) return false;
        if (!config.worldActive()) return true;      // vanilla path
        if (proof == null || !proof.complete()) return true;
        // Time, weather and sleep are read by players/other systems every
        // tick; never skip them on a proof alone.
        return switch (work) {
            case TIME_OF_DAY, WEATHER, SLEEP_CHECK -> true;
            default -> false;
        };
    }

    /**
     * Sleeping rule (spec 4.1): night is skipped only when at least one
     * player is in the dimension, every non-spectator player there is
     * sleeping, and the required sleeping percentage is met. Percentages
     * are clamped to 0..100; 0 means a single sleeper suffices.
     */
    public static boolean canSkipNight(int playersInDimension,
                                       int sleepingPlayers,
                                       int requiredPercent) {
        if (playersInDimension <= 0 || sleepingPlayers <= 0) return false;
        if (sleepingPlayers > playersInDimension) return false;
        int pct = Math.max(0, Math.min(100, requiredPercent));
        // Ceiling division so e.g. 50% of 3 players needs 2 sleepers.
        int needed = (int) Math.ceil(playersInDimension * pct / 100.0);
        return sleepingPlayers >= Math.max(1, needed);
    }

    /**
     * Deterministic scheduled-tick queue: entries fire in
     * (dueTick, priority, insertion order) sequence, matching the
     * observable ordering contract for scheduled block/fluid ticks.
     * Lower priority value fires first within the same tick.
     */
    public static final class Schedule<T> {
        private record Entry<T>(long dueTick, int priority, long seq, T value) {}

        private final PriorityQueue<Entry<T>> queue = new PriorityQueue<>(
                Comparator.<Entry<T>>comparingLong(Entry::dueTick)
                        .thenComparingInt(Entry::priority)
                        .thenComparingLong(Entry::seq));
        private long nextSeq;

        public void schedule(long dueTick, int priority, T value) {
            if (value == null) throw new IllegalArgumentException("value");
            queue.add(new Entry<>(dueTick, priority, nextSeq++, value));
        }

        /** Remove and return everything due at or before {@code now}, in order. */
        public List<T> drainDue(long now) {
            List<T> out = new ArrayList<>();
            while (!queue.isEmpty() && queue.peek().dueTick() <= now) {
                out.add(queue.poll().value());
            }
            return out;
        }

        public int size() { return queue.size(); }
        public boolean isEmpty() { return queue.isEmpty(); }
        /** Earliest due tick, or Long.MAX_VALUE when empty. */
        public long nextDueTick() {
            return queue.isEmpty() ? Long.MAX_VALUE : queue.peek().dueTick();
        }
        public void clear() { queue.clear(); }
    }
}
