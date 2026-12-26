package com.arzh.vexor.feature.tick;

/**
 * Pure decision for throttling far-away block entities: tick them only once
 * every {@code intervalTicks} instead of every tick.
 *
 * <p><b>Gameplay-changing, therefore default off.</b> Skipping a block
 * entity tick delays whatever it does (smelting, hopper transfers, growth,
 * redstone timing...), so this must stay opt-in, must never be enabled by a
 * preset, and must fail open to vanilla: every unknown, degenerate or
 * protected case returns "tick". This class only decides; the adapter owns
 * all game contact (nearest-player distance, exempt types, wake signals)
 * and must re-check the decision every tick rather than caching a skip.
 *
 * <p>Skips are staggered by a deterministic hash of the block position, so
 * a field of far block entities spreads its ticks across the interval
 * instead of all landing on the same tick and spiking it. The same
 * position always gets the same phase, on every restart, with no state.
 */
public final class TickSkipLogic {
    /** Gameplay throttle: off unless the user explicitly opts in. */
    public static final boolean DEFAULT_ENABLED = false;
    /** Only block entities strictly farther than this may be throttled. */
    public static final double DEFAULT_FAR_DISTANCE_BLOCKS = 64.0;
    /** Throttled block entities tick once per this many ticks. */
    public static final int DEFAULT_INTERVAL_TICKS = 4;
    /**
     * Hard cap on the interval (one second): a typo in config must not be
     * able to effectively freeze far block entities.
     */
    public static final int MAX_INTERVAL_TICKS = 20;

    private TickSkipLogic() {}

    /**
     * Immutable settings snapshot. Values are normalised on construction so
     * a bad config can only ever disable throttling, never widen it: a
     * non-finite or non-positive distance becomes 0 (disabled) and the
     * interval is clamped to {@code [1, MAX_INTERVAL_TICKS]} (1 = tick
     * every tick = disabled).
     */
    public record Config(boolean enabled, double farDistanceBlocks, int intervalTicks) {
        public Config {
            if (!Double.isFinite(farDistanceBlocks) || farDistanceBlocks <= 0.0) {
                farDistanceBlocks = 0.0;
            }
            intervalTicks = Math.max(1, Math.min(MAX_INTERVAL_TICKS, intervalTicks));
        }

        /** The shipped defaults: disabled. */
        public static Config defaults() {
            return new Config(DEFAULT_ENABLED, DEFAULT_FAR_DISTANCE_BLOCKS,
                    DEFAULT_INTERVAL_TICKS);
        }

        /** True when this config can never skip anything. */
        public boolean isDisabled() {
            return !enabled || farDistanceBlocks <= 0.0 || intervalTicks <= 1;
        }
    }

    /**
     * @param config             settings snapshot; {@code null} ticks
     * @param distanceSqToPlayer squared distance to the nearest player;
     *                           pass {@code NaN}/infinity when unknown or
     *                           when there is no player — both tick
     * @param gameTick           current game tick (any value; floor-modded)
     * @param blockX             block entity position, for staggering
     * @param blockY             block entity position, for staggering
     * @param blockZ             block entity position, for staggering
     * @param exempt             caller-marked never-throttle (whitelisted
     *                           type, player-interacted, in a force-loaded
     *                           chunk, ...); always ticks
     * @param wakePending        something changed that the block entity must
     *                           react to now (neighbour/inventory/redstone
     *                           change, first tick after load, ...); always
     *                           ticks, and the caller clears the flag only
     *                           after that tick has run
     * @return true only when this tick may be skipped
     */
    public static boolean shouldSkip(Config config, double distanceSqToPlayer,
                                     long gameTick, int blockX, int blockY, int blockZ,
                                     boolean exempt, boolean wakePending) {
        if (config == null || config.isDisabled() || exempt || wakePending) return false;
        if (!isFar(config, distanceSqToPlayer)) return false;
        int interval = config.intervalTicks();
        // Exactly one tick in every interval runs: the one matching this
        // position's phase. All other ticks skip.
        return Math.floorMod(gameTick, (long) interval) != phase(blockX, blockY, blockZ, interval);
    }

    /** Inverse of {@link #shouldSkip}, for adapters that read better this way. */
    public static boolean shouldTick(Config config, double distanceSqToPlayer,
                                     long gameTick, int blockX, int blockY, int blockZ,
                                     boolean exempt, boolean wakePending) {
        return !shouldSkip(config, distanceSqToPlayer, gameTick,
                blockX, blockY, blockZ, exempt, wakePending);
    }

    /**
     * True when the distance alone makes a block entity eligible for
     * throttling: strictly beyond the configured distance. At or inside the
     * boundary, and for any unknown distance, it ticks every tick.
     */
    public static boolean isFar(Config config, double distanceSqToPlayer) {
        if (config == null || config.isDisabled()) return false;
        if (!Double.isFinite(distanceSqToPlayer) || distanceSqToPlayer < 0.0) return false;
        double limit = config.farDistanceBlocks();
        return distanceSqToPlayer > limit * limit;
    }

    /**
     * Deterministic stagger slot in {@code [0, intervalTicks)} for a
     * position. Neighbouring positions land in different slots (the
     * multipliers are odd and the final xor-shift avalanches low bits), so
     * a dense far-away farm does not tick all at once. An interval of 1 or
     * less always yields slot 0, i.e. tick every tick.
     */
    public static int phase(int blockX, int blockY, int blockZ, int intervalTicks) {
        if (intervalTicks <= 1) return 0;
        int interval = Math.min(MAX_INTERVAL_TICKS, intervalTicks);
        int hash = blockX * 0x9E3779B1;
        hash ^= blockY * 0x85EBCA6B;
        hash ^= blockZ * 0xC2B2AE35;
        hash ^= hash >>> 13;
        hash *= 0x27D4EB2F;
        hash ^= hash >>> 15;
        return Math.floorMod(hash, interval);
    }
}
