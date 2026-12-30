package com.arzh.vexor.chronictick.ai;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Caches block-state checks made along a path (spec section 5.1), keyed by
 * block position, probe kind, a context fingerprint (mob size, abilities,
 * anything else the check reads), and the world-change version.
 *
 * <p>Strict invalidation: any world-version change clears the cache, so a
 * block placed or removed since the probe can never be answered from a
 * stale entry. Callers that cannot bump a world version on block change
 * must not use this cache.
 */
public final class PathProbeCache {

    private record Key(
            int blockX, int blockY, int blockZ, int probeKind, long contextFingerprint, long worldVersion) {
    }

    private final int maxEntries;
    private final Map<Key, Boolean> entries = new HashMap<>();
    private long lastSeenWorldVersion;
    private boolean worldVersionSeen;
    private long hits;
    private long misses;

    public PathProbeCache(int maxEntries) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive");
        }
        this.maxEntries = maxEntries;
    }

    public boolean probe(
            AiConfig config,
            int blockX,
            int blockY,
            int blockZ,
            int probeKind,
            long contextFingerprint,
            long worldVersion,
            BooleanSupplier check) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(check, "check");

        if (!worldVersionSeen || worldVersion != lastSeenWorldVersion) {
            entries.clear();
            lastSeenWorldVersion = worldVersion;
            worldVersionSeen = true;
        }

        if (!config.canCachePathProbes()) {
            misses++;
            return check.getAsBoolean();
        }

        Key key = new Key(blockX, blockY, blockZ, probeKind, contextFingerprint, worldVersion);
        Boolean cached = entries.get(key);
        if (cached != null) {
            hits++;
            return cached;
        }

        misses++;
        boolean result = check.getAsBoolean();
        if (entries.size() >= maxEntries) {
            entries.clear();
        }
        entries.put(key, result);
        return result;
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }

    public long hits() {
        return hits;
    }

    public long misses() {
        return misses;
    }
}
