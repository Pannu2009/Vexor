package com.arzh.vexor.chronictick.world;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Chunk access caching and dirty-flag discipline (spec 4.2).
 *
 * Keys always include dimension identity. Caches invalidate on chunk
 * unload, section change and dimension change; a stale hit returning a
 * wrong chunk is treated as a release-blocking bug, so every lookup
 * re-checks the full key before returning a cached value.
 * Coordinate maths uses floor division so negative positions land in
 * the correct chunk/section (spec edge case).
 */
public final class ChunkCache<C> {

    /** Identity of one chunk column in one dimension. */
    public record ChunkKey(String dimension, int chunkX, int chunkZ) {
        public ChunkKey {
            if (dimension == null || dimension.isEmpty())
                throw new IllegalArgumentException("dimension");
        }
        public static ChunkKey ofBlock(String dim, int blockX, int blockZ) {
            return new ChunkKey(dim, Math.floorDiv(blockX, 16),
                    Math.floorDiv(blockZ, 16));
        }
        /** Pack chunk coords into one long (x in high half, z in low). */
        public long packed() { return pack(chunkX, chunkZ); }
        public static long pack(int chunkX, int chunkZ) {
            return ((long) chunkX << 32) | (chunkZ & 0xFFFF_FFFFL);
        }
        public static int unpackX(long packed) { return (int) (packed >> 32); }
        public static int unpackZ(long packed) { return (int) packed; }
    }

    /** Identity of one 16x16x16 section. */
    public record SectionKey(String dimension, int chunkX, int sectionY, int chunkZ) {
        public static SectionKey ofBlock(String dim, int x, int y, int z) {
            return new SectionKey(dim, Math.floorDiv(x, 16),
                    Math.floorDiv(y, 16), Math.floorDiv(z, 16));
        }
        public ChunkKey chunk() { return new ChunkKey(dimension, chunkX, chunkZ); }
        /** Local 0..15 coordinate inside the section for a block coord. */
        public static int local(int blockCoord) {
            return Math.floorMod(blockCoord, 16);
        }
    }

    /** Packed block position helpers (26 bits x, 12 bits y, 26 bits z). */
    public static final class Pos {
        private Pos() {}
        public static long pack(int x, int y, int z) {
            return ((long) (x & 0x3FF_FFFF) << 38)
                    | ((long) (y & 0xFFF) << 26)
                    | (z & 0x3FF_FFFF);
        }
        public static int x(long p) { return (int) (p >> 38); }
        public static int y(long p) { return (int) (p << 26 >> 52); }
        public static int z(long p) { return (int) (p << 38 >> 38); }
        /** Neighbour offsets in a fixed, documented order: down, up,
         *  north, south, west, east. Ordering is observable in some
         *  update paths, so it must never silently change. */
        public static final int[][] NEIGHBOURS = {
                {0, -1, 0}, {0, 1, 0}, {0, 0, -1},
                {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    }

    private final WorldConfig config;
    private final int capacity;
    // Access-ordered map = simple LRU; eldest entry evicted past capacity.
    private final LinkedHashMap<ChunkKey, C> entries;
    private final Map<SectionKey, Boolean> dirtySections = new HashMap<>();

    private ChunkKey lastKey;
    private C lastValue;
    private String lastDimension;

    private long hits, misses;

    public ChunkCache(WorldConfig config, int capacity) {
        this.config = config == null ? new WorldConfig() : config;
        this.capacity = Math.max(1, capacity);
        this.entries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(
                    Map.Entry<ChunkKey, C> eldest) {
                return size() > ChunkCache.this.capacity;
            }
        };
    }

    /**
     * Look up a chunk, resolving through {@code loader} on a miss.
     * A loader returning null means "not loaded": nothing is cached, so
     * a chunk that loads later in the same tick is seen correctly
     * (async load completing mid-tick, spec 4.2 edge case).
     */
    public C get(String dimension, int blockX, int blockZ,
                 java.util.function.Function<ChunkKey, C> loader) {
        ChunkKey key = ChunkKey.ofBlock(dimension, blockX, blockZ);
        if (!dimension.equals(lastDimension)) {
            // Dimension change invalidates the last-access slot outright.
            lastKey = null; lastValue = null; lastDimension = dimension;
        }
        if (config.chunkCacheActive()) {
            if (key.equals(lastKey) && lastValue != null) { hits++; return lastValue; }
            C cached = entries.get(key);
            if (cached != null) {
                hits++;
                lastKey = key; lastValue = cached;
                return cached;
            }
        }
        misses++;
        C loaded = loader.apply(key);
        if (loaded != null && config.chunkCacheActive()) {
            entries.put(key, loaded);
            lastKey = key; lastValue = loaded;
        }
        return loaded;
    }

    /** Chunk unload: drop every trace of that column (spec 4.2). */
    public void invalidateChunk(ChunkKey key) {
        entries.remove(key);
        if (key.equals(lastKey)) { lastKey = null; lastValue = null; }
        dirtySections.keySet().removeIf(s -> s.chunk().equals(key));
    }

    public void invalidateDimension(String dimension) {
        entries.keySet().removeIf(k -> k.dimension().equals(dimension));
        dirtySections.keySet().removeIf(s -> s.dimension().equals(dimension));
        if (dimension.equals(lastDimension)) { lastKey = null; lastValue = null; }
    }

    public void clear() {
        entries.clear(); dirtySections.clear();
        lastKey = null; lastValue = null; lastDimension = null;
    }

    // ---- Dirty-flag discipline: unchanged structures are not rescanned.

    public void markSectionDirty(SectionKey key) { dirtySections.put(key, Boolean.TRUE); }
    public boolean isSectionDirty(SectionKey key) {
        return dirtySections.getOrDefault(key, Boolean.FALSE);
    }
    /** Mark clean after a scan; returns whether it had been dirty. */
    public boolean consumeSectionDirty(SectionKey key) {
        return dirtySections.remove(key) != null;
    }
    public int dirtySectionCount() { return dirtySections.size(); }

    public int size() { return entries.size(); }
    public long hits() { return hits; }
    public long misses() { return misses; }
}
