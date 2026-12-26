package com.arzh.vexor.feature.world;

/**
 * Pure spawn-chunk ticket policy. No Minecraft classes: the server adapter
 * supplies plain facts about a chunk and acts on the returned decision at
 * the ticket layer only (it never unloads a chunk directly, and never
 * touches chunk generation, ticking, or saved data).
 *
 * <p>Vanilla keeps the chunks around world spawn loaded and ticking even
 * with nobody nearby, which costs memory and tick time on small servers
 * and single-player worlds. Suppressing only the spawn ticket lets those
 * chunks unload like any other unvisited chunk. That is a gameplay-visible
 * change — always-on farms, redstone clocks, and iron farms built in spawn
 * chunks stop running when no player is near — so the policy is opt-in
 * and <b>off by default</b>, and changing it requires a restart (tickets
 * are placed when the world loads).
 *
 * <p>Fail-safe by construction: disabled, unknown, non-overworld, or
 * out-of-area input always means "keep vanilla behaviour". An explicit
 * forceload always wins over this policy, as does any other ticket
 * (player, portal, mod) keeping the chunk loaded for its own reasons.
 */
public final class SpawnChunkLogic {

    /** Opt-in only: spawn chunks behave exactly like vanilla until enabled. */
    public static final boolean DEFAULT_ENABLED = false;

    /**
     * Default spawn-area radius in chunks (Chebyshev distance from the
     * spawn chunk), used only to decide which chunks the policy may
     * consider. Matches the radius vanilla applies around spawn; the
     * adapter should pass the world's actual configured radius when it
     * differs, via {@link Policy#of(boolean, int)}.
     */
    public static final int DEFAULT_RADIUS_CHUNKS = 2;

    /** Hard cap so a bad config value cannot claim half the world. */
    public static final int MAX_RADIUS_CHUNKS = 32;

    /** Ticket placement happens at world load; toggling needs a restart. */
    public static final boolean RESTART_REQUIRED = true;

    private SpawnChunkLogic() {}

    /** What the adapter should do with a chunk's spawn ticket. */
    public enum Decision {
        /** Policy off, unknown, or not applicable: leave vanilla tickets alone. */
        KEEP_VANILLA,
        /** Chunk is explicitly forceloaded: forceload always wins. */
        KEEP_FORCELOADED,
        /** Some other ticket (player, portal, mod) keeps this chunk loaded. */
        KEEP_OTHER_TICKET,
        /** Remove/skip only the spawn ticket; the chunk may then unload. */
        SUPPRESS_SPAWN_TICKET
    }

    /**
     * Immutable policy snapshot. Construct via {@link #defaults()} or
     * {@link #of(boolean, int)}; the radius is always clamped to
     * {@code [0, MAX_RADIUS_CHUNKS]}.
     */
    public record Policy(boolean enabled, int radiusChunks) {
        public Policy {
            radiusChunks = clampRadius(radiusChunks);
        }

        /** The shipped default: disabled, vanilla spawn chunks. */
        public static Policy defaults() {
            return new Policy(DEFAULT_ENABLED, DEFAULT_RADIUS_CHUNKS);
        }

        public static Policy of(boolean enabled, int radiusChunks) {
            return new Policy(enabled, radiusChunks);
        }

        /** Number of chunks in the square spawn area this policy covers. */
        public long areaChunkCount() {
            return chunkCount(radiusChunks);
        }
    }

    /** Clamp a configured radius; negative means "no area" and becomes 0. */
    public static int clampRadius(int radiusChunks) {
        if (radiusChunks < 0) return 0;
        return Math.min(radiusChunks, MAX_RADIUS_CHUNKS);
    }

    /** Chunks in a square of the given radius: {@code (2r + 1)^2}. */
    public static long chunkCount(int radiusChunks) {
        long side = 2L * clampRadius(radiusChunks) + 1L;
        return side * side;
    }

    /**
     * True when {@code (chunkX, chunkZ)} lies in the square spawn area:
     * Chebyshev distance from the spawn chunk no greater than the radius.
     * Overflow-safe for extreme chunk coordinates.
     */
    public static boolean inSpawnArea(int chunkX, int chunkZ,
                                      int spawnChunkX, int spawnChunkZ,
                                      int radiusChunks) {
        long dx = Math.abs((long) chunkX - spawnChunkX);
        long dz = Math.abs((long) chunkZ - spawnChunkZ);
        long radius = clampRadius(radiusChunks);
        return dx <= radius && dz <= radius;
    }

    /**
     * Core decision for one chunk.
     *
     * @param policy            current policy; {@code null} means vanilla
     * @param overworld         spawn chunks exist only in the overworld
     * @param inSpawnArea       chunk is inside the spawn area (see
     *                          {@link #inSpawnArea}); outside it the policy
     *                          has nothing to say
     * @param forceLoaded       chunk is explicitly forceloaded
     * @param hasNonSpawnTicket another ticket already keeps this chunk
     *                          loaded (nearby player, portal, another mod)
     */
    public static Decision decide(Policy policy, boolean overworld,
                                  boolean inSpawnArea, boolean forceLoaded,
                                  boolean hasNonSpawnTicket) {
        if (policy == null || !policy.enabled()) return Decision.KEEP_VANILLA;
        if (!overworld || !inSpawnArea) return Decision.KEEP_VANILLA;
        if (forceLoaded) return Decision.KEEP_FORCELOADED;
        if (hasNonSpawnTicket) return Decision.KEEP_OTHER_TICKET;
        return Decision.SUPPRESS_SPAWN_TICKET;
    }

    /** Coordinate convenience overload of {@link #decide}. */
    public static Decision decide(Policy policy, boolean overworld,
                                  int chunkX, int chunkZ,
                                  int spawnChunkX, int spawnChunkZ,
                                  boolean forceLoaded,
                                  boolean hasNonSpawnTicket) {
        if (policy == null) return Decision.KEEP_VANILLA;
        return decide(policy, overworld,
                inSpawnArea(chunkX, chunkZ, spawnChunkX, spawnChunkZ,
                        policy.radiusChunks()),
                forceLoaded, hasNonSpawnTicket);
    }

    /** True only when the spawn ticket — and nothing else — may be dropped. */
    public static boolean shouldSuppressSpawnTicket(Policy policy,
                                                    boolean overworld,
                                                    boolean inSpawnArea,
                                                    boolean forceLoaded,
                                                    boolean hasNonSpawnTicket) {
        return decide(policy, overworld, inSpawnArea, forceLoaded,
                hasNonSpawnTicket) == Decision.SUPPRESS_SPAWN_TICKET;
    }

    /**
     * Whether enabling the policy must warn the player first: always-on
     * contraptions in spawn chunks (farms, redstone clocks) will stop
     * when nobody is nearby, unless their chunks are forceloaded.
     *
     * @param spawnAreaHasAlwaysOnContraption caller-detected or
     *        user-declared presence of such a build; when the caller
     *        cannot know, it should pass {@code true} so the warning
     *        is shown rather than silently skipped
     */
    public static boolean needsFarmWarning(Policy policy,
                                           boolean spawnAreaHasAlwaysOnContraption) {
        return policy != null && policy.enabled()
                && spawnAreaHasAlwaysOnContraption;
    }

    /** Plain-words diagnostic for logs / {@code explain()} output. */
    public static String explain(Policy policy) {
        if (policy == null || !policy.enabled()) {
            return "Spawn chunks: vanilla (policy off by default; "
                    + "enabling it needs a restart).";
        }
        return "Spawn chunks: spawn ticket suppressed within radius "
                + policy.radiusChunks() + " chunks (" + policy.areaChunkCount()
                + " chunks) so they can unload with nobody nearby. "
                + "Forceloaded chunks and chunks with other tickets stay "
                + "loaded. Always-on farms/redstone in spawn chunks will "
                + "stop unless forceloaded. Takes effect after a restart.";
    }
}
