package com.arzh.vexor.chronictick.ai;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Caches target-visibility answers (spec section 5.1) under a key that
 * captures everything the answer depends on: observer, target, an exact
 * geometry fingerprint, and the world-change version.
 *
 * <p>The world version must increase on any block change that could affect
 * a sight line; a version change makes every older entry unreachable and
 * clears the cache. The geometry fingerprint must change whenever either
 * eye/target position moves at all — {@link #geometryFingerprint} mixes the
 * exact bits of the six coordinates, so no movement is rounded away.
 * Protected mobs are never served from the cache.
 */
public final class VisibilityCache {

    private record Key(long observerId, long targetId, long geometryFingerprint, long worldVersion) {
    }

    private final int maxEntries;
    private final Map<Key, Boolean> entries = new HashMap<>();
    private long lastSeenWorldVersion;
    private boolean worldVersionSeen;
    private long hits;
    private long misses;

    public VisibilityCache(int maxEntries) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive");
        }
        this.maxEntries = maxEntries;
    }

    /** Exact-bit fingerprint of an eye position and a target position. */
    public static long geometryFingerprint(
            double eyeX, double eyeY, double eyeZ, double targetX, double targetY, double targetZ) {
        long hash = 0xcbf29ce484222325L;
        hash = mix(hash, Double.doubleToLongBits(eyeX));
        hash = mix(hash, Double.doubleToLongBits(eyeY));
        hash = mix(hash, Double.doubleToLongBits(eyeZ));
        hash = mix(hash, Double.doubleToLongBits(targetX));
        hash = mix(hash, Double.doubleToLongBits(targetY));
        hash = mix(hash, Double.doubleToLongBits(targetZ));
        return hash;
    }

    private static long mix(long hash, long value) {
        hash ^= value;
        hash *= 0x100000001b3L;
        hash ^= hash >>> 29;
        return hash;
    }

    public boolean visible(
            AiConfig config,
            MobContext observer,
            long targetId,
            long geometryFingerprint,
            long worldVersion,
            BooleanSupplier raycast) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(observer, "observer");
        Objects.requireNonNull(raycast, "raycast");

        if (!worldVersionSeen || worldVersion != lastSeenWorldVersion) {
            entries.clear();
            lastSeenWorldVersion = worldVersion;
            worldVersionSeen = true;
        }

        if (!config.canCacheVisibility() || observer.protectedFromAiSkip()) {
            misses++;
            return raycast.getAsBoolean();
        }

        Key key = new Key(observer.entityId(), targetId, geometryFingerprint, worldVersion);
        Boolean cached = entries.get(key);
        if (cached != null) {
            hits++;
            return cached;
        }

        misses++;
        boolean result = raycast.getAsBoolean();
        if (entries.size() >= maxEntries) {
            entries.clear();
        }
        entries.put(key, result);
        return result;
    }

    public void invalidateObserver(long observerId) {
        entries.keySet().removeIf(key -> key.observerId() == observerId);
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
