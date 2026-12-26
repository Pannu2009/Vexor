package com.arzh.vexor.feature.visual;

/**
 * Pure particle-budget decisions. No Minecraft classes, no state, no
 * allocation: the client adapter supplies the live particle count and the
 * configured cap, and this class says whether a spawn fits.
 *
 * <p>Conventions follow the rest of VEXOR: a cap of {@code <= 0} means
 * "no limit" (same as the draw-distance settings), and degenerate input
 * fails open — an unknown count never blocks a spawn.
 *
 * <p>Headroom is reserved by priority so ambient decoration cannot starve
 * gameplay feedback: {@link Priority#LOW} spawns stop at 3/4 of the cap,
 * {@link Priority#NORMAL} at 9/10, {@link Priority#HIGH} may use the whole
 * cap, and {@link Priority#CRITICAL} is exempt entirely.
 */
public final class ParticleCapLogic {

    /** How much of the budget a spawn is allowed to consume. */
    public enum Priority {
        /** Ambient decoration (smoke, drips, falling leaves). */
        LOW,
        /** Ordinary world particles. */
        NORMAL,
        /** Combat / interaction feedback the player reads. */
        HIGH,
        /** Never capped (e.g. the player's own feedback). */
        CRITICAL
    }

    private ParticleCapLogic() {}

    /**
     * The count at which spawns of this priority stop. Returns
     * {@link Integer#MAX_VALUE} when there is no effective limit
     * (unlimited cap, or {@link Priority#CRITICAL}).
     */
    public static int limitFor(int cap, Priority priority) {
        if (cap <= 0 || priority == Priority.CRITICAL) return Integer.MAX_VALUE;
        return switch (priority == null ? Priority.NORMAL : priority) {
            case LOW -> (int) (cap * 3L / 4L);
            case NORMAL -> (int) (cap * 9L / 10L);
            case HIGH, CRITICAL -> cap;
        };
    }

    /** Whether one more particle of this priority fits in the budget. */
    public static boolean shouldSpawn(int currentCount, int cap, Priority priority) {
        return Math.max(currentCount, 0) < limitFor(cap, priority);
    }

    /** {@link #shouldSpawn} at {@link Priority#NORMAL}. */
    public static boolean shouldSpawn(int currentCount, int cap) {
        return shouldSpawn(currentCount, cap, Priority.NORMAL);
    }

    /**
     * How many of a requested batch fit right now, in
     * {@code [0, requested]}. Lets a burst emitter spawn a partial batch
     * instead of all-or-nothing.
     */
    public static int admitted(int requested, int currentCount, int cap, Priority priority) {
        if (requested <= 0) return 0;
        long room = (long) limitFor(cap, priority) - Math.max(currentCount, 0);
        if (room <= 0) return 0;
        return (int) Math.min(requested, room);
    }

    /**
     * Slots left for this priority, never negative.
     * {@link Integer#MAX_VALUE} means unlimited.
     */
    public static int remaining(int currentCount, int cap, Priority priority) {
        long room = (long) limitFor(cap, priority) - Math.max(currentCount, 0);
        if (room <= 0) return 0;
        return (int) Math.min(room, Integer.MAX_VALUE);
    }

    /**
     * How far the live count is over the hard cap — e.g. how many oldest
     * particles to retire after the cap is lowered. 0 when unlimited or
     * within budget. Priority headroom does not count as excess: particles
     * already alive are never culled just for being low priority.
     */
    public static int excess(int currentCount, int cap) {
        if (cap <= 0) return 0;
        return Math.max(0, currentCount - cap);
    }

    /** Live count as a fraction of the hard cap; 0 when unlimited. May exceed 1. */
    public static double utilization(int currentCount, int cap) {
        if (cap <= 0) return 0.0;
        return Math.max(currentCount, 0) / (double) cap;
    }

    /**
     * Graceful-degradation keep fraction for incoming LOW/NORMAL spawns:
     * 1.0 up to the LOW limit (3/4 of cap), then falling linearly to 0 at
     * the hard cap. Thinning probabilistically in that band spreads the
     * remaining budget across emitters instead of letting whichever emitter
     * fired first hog the last slots until the hard cutoff.
     */
    public static double keepFraction(int currentCount, int cap) {
        if (cap <= 0) return 1.0;
        int current = Math.max(currentCount, 0);
        int soft = limitFor(cap, Priority.LOW);
        if (current <= soft) return 1.0;
        if (current >= cap) return 0.0;
        return (cap - current) / (double) (cap - soft);
    }

    /**
     * {@link #shouldSpawn} plus deterministic thinning in the
     * {@link #keepFraction} band. HIGH and CRITICAL spawns are never
     * thinned, only hard-capped (or exempt).
     *
     * <p>{@code seed} must vary per spawn attempt (a spawn counter works);
     * reusing one seed per particle type would make that type all-or-nothing.
     * The same seed and count always give the same answer, so there is no
     * flicker if the caller re-asks.
     */
    public static boolean shouldSpawnThinned(int currentCount, int cap, Priority priority, long seed) {
        if (!shouldSpawn(currentCount, cap, priority)) return false;
        if (priority == Priority.HIGH || priority == Priority.CRITICAL) return true;
        double fraction = keepFraction(currentCount, cap);
        return fraction >= 1.0 || deterministicUnit(seed) < fraction;
    }

    /**
     * Deterministic hash of {@code seed} to a uniform value in {@code [0, 1)}
     * (SplitMix64 finalizer). Pure and stable across runs and JVMs, unlike
     * {@code Random} seeded per call.
     */
    public static double deterministicUnit(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return (z >>> 11) * 0x1.0p-53;
    }

    /**
     * One AIMD step of an adaptive cap toward a frame-time target: shrink
     * 10% when over target, grow 5% when comfortably under it
     * (&lt; 80% of target), hold in between so the cap does not oscillate.
     * The result stays within {@code [max(1, baseCap / 10), baseCap]} — the
     * budget can tighten under load but never vanish or exceed the
     * configured cap. An unlimited {@code baseCap} stays unlimited.
     *
     * <p>The caller owns the state: keep the returned value, feed it back
     * as {@code currentCap} next step, pass a smoothed frame time (EMA),
     * and step at most about once a second. A {@code currentCap <= 0}
     * (not yet adapted) starts from {@code baseCap}. Invalid timings hold
     * the current cap (clamped) rather than guessing.
     */
    public static int adaptCap(int currentCap, int baseCap, double frameMillis, double targetMillis) {
        if (baseCap <= 0) return 0;
        int floor = Math.max(1, baseCap / 10);
        int current = currentCap <= 0 ? baseCap
                : Math.min(Math.max(currentCap, floor), baseCap);
        if (!Double.isFinite(frameMillis) || !Double.isFinite(targetMillis)
                || frameMillis <= 0 || targetMillis <= 0) {
            return current;
        }
        if (frameMillis > targetMillis) {
            int shrunk = Math.min((int) (current * 0.90), current - 1);
            return Math.max(floor, shrunk);
        }
        if (frameMillis < targetMillis * 0.8) {
            int grown = Math.max((int) Math.ceil(current * 1.05), current + 1);
            return Math.min(baseCap, grown);
        }
        return current;
    }
}
