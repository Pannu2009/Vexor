package com.arzh.vexor.feature.tick;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure look-angle cache for mob AI. No Minecraft classes: the tick adapter
 * supplies the eye-to-target delta and the current tick, and applies the
 * returned angles itself.
 *
 * <p>Repeated lookups for the same delta within a short tick window (several
 * goals and the look control asking in one tick, a stationary mob watching a
 * stationary target) reuse the first computed yaw/pitch instead of redoing
 * the trigonometry. Fail-open by construction: a miss, an expired entry, a
 * disabled cache or any degenerate input means "compute it the vanilla way"
 * — the cache can only ever hand back angles {@link #compute} produced.
 *
 * <p>Exactness: with {@code quantum <= 0} (see {@link #exact}) the key is the
 * exact bit pattern of the delta, so a hit returns bit-identical angles and
 * no detection, target or timing behaviour can change. A positive quantum
 * keys on the delta rounded to that grid and reuses the first angles stored
 * for the cell, which is an approximation (bounded by roughly
 * {@code quantum / distance} radians); it is opt-in only and must stay off
 * by default.
 *
 * <p>Bounded: at most {@code maxEntries} entries (hard-capped at
 * {@link #MAX_ENTRIES_CAP}), least-recently-used evicted first, and entries
 * older than {@code ttlTicks} are never served. Not thread-safe: one cache
 * per server thread, mutated only on that thread.
 */
public final class AiCacheLogic {
    /** Yaw in [-180, 180), pitch in [-90, 90], both degrees. */
    public record LookAngles(double yawDeg, double pitchDeg) {}

    /** Hit/miss accounting for diagnostics; counters only ever grow. */
    public record Stats(long hits, long misses, long expirations, long evictions) {}

    /** Config can ask for less, never for an unbounded cache. */
    public static final int MAX_ENTRIES_CAP = 65_536;

    private record Key(long x, long y, long z) {}

    private record Entry(LookAngles angles, long storedTick) {}

    private final int maxEntries;
    private final long ttlTicks;
    private final double quantum;
    // Access-ordered so the first entry iterated is the least recently used.
    private final LinkedHashMap<Key, Entry> entries = new LinkedHashMap<>(64, 0.75f, true);

    private long hits;
    private long misses;
    private long expirations;
    private long evictions;

    /**
     * @param maxEntries entry bound; {@code <= 0} disables storing entirely
     * @param ttlTicks   max age in ticks a stored entry may be served at;
     *                   {@code 0} means same-tick reuse only, {@code < 0}
     *                   disables storing entirely
     * @param quantum    grid size in blocks for approximate keying;
     *                   {@code <= 0} (or non-finite) means exact keying
     */
    public AiCacheLogic(int maxEntries, long ttlTicks, double quantum) {
        this.maxEntries = Math.min(maxEntries, MAX_ENTRIES_CAP);
        this.ttlTicks = ttlTicks;
        this.quantum = Double.isFinite(quantum) && quantum > 0 ? quantum : 0.0;
    }

    /** Exact-key cache: hits are bit-identical to recomputing. Default form. */
    public static AiCacheLogic exact(int maxEntries, long ttlTicks) {
        return new AiCacheLogic(maxEntries, ttlTicks, 0.0);
    }

    /**
     * Uncached baseline and correctness oracle. Convention: yaw 0 faces +Z,
     * yaw +90 faces -X, pitch is negative looking up.
     *
     * @return the angles, or {@code null} for a zero or non-finite delta,
     *         where the caller must keep its current rotation (vanilla
     *         behaviour for "no direction to look in")
     */
    public static LookAngles compute(double dx, double dy, double dz) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return null;
        if (dx == 0.0 && dy == 0.0 && dz == 0.0) return null;
        double horizontal = Math.hypot(dx, dz);
        double yaw = wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)));
        double pitch = clampPitch(-Math.toDegrees(Math.atan2(dy, horizontal)));
        return new LookAngles(yaw, pitch);
    }

    /**
     * Cached lookup. Returns exactly what {@link #compute} would for this
     * delta in exact mode; in quantum mode a hit may return the angles first
     * computed for this grid cell. {@code null} means degenerate delta: keep
     * the current rotation.
     */
    public LookAngles lookup(double dx, double dy, double dz, long tick) {
        if (!enabled()) {
            misses++;
            return compute(dx, dy, dz);
        }
        Key key = keyFor(dx, dy, dz);
        if (key == null) { // degenerate or unkeyable: never stored, never served
            misses++;
            return compute(dx, dy, dz);
        }
        Entry entry = entries.get(key);
        if (entry != null) {
            long age = tick - entry.storedTick();
            // age < 0: tick went backwards (world reload / new level), so the
            // entry belongs to another timeline and must not be served.
            if (age >= 0 && age <= ttlTicks) {
                hits++;
                return entry.angles();
            }
            entries.remove(key);
            expirations++;
        }
        misses++;
        LookAngles angles = compute(dx, dy, dz);
        if (angles == null) return null;
        if (entries.size() >= maxEntries) evictEldest();
        entries.put(key, new Entry(angles, tick));
        return angles;
    }

    /** Drops every entry (level unload, feature toggle). Stats are kept. */
    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }

    public boolean enabled() {
        return maxEntries > 0 && ttlTicks >= 0;
    }

    public Stats stats() {
        return new Stats(hits, misses, expirations, evictions);
    }

    /** Wraps an angle to [-180, 180). Non-finite input wraps to 0. */
    public static double wrapDegrees(double degrees) {
        if (!Double.isFinite(degrees)) return 0.0;
        double wrapped = degrees % 360.0;
        if (wrapped >= 180.0) wrapped -= 360.0;
        else if (wrapped < -180.0) wrapped += 360.0;
        return wrapped == 0.0 ? 0.0 : wrapped; // normalise -0.0
    }

    /** Clamps pitch to [-90, 90]. Non-finite input clamps to 0. */
    public static double clampPitch(double pitchDeg) {
        if (!Double.isFinite(pitchDeg)) return 0.0;
        return Math.max(-90.0, Math.min(90.0, pitchDeg));
    }

    private void evictEldest() {
        Iterator<Map.Entry<Key, Entry>> it = entries.entrySet().iterator();
        if (it.hasNext()) {
            it.next();
            it.remove();
            evictions++;
        }
    }

    /** Null when the delta cannot be keyed safely; caller falls back to compute. */
    private Key keyFor(double dx, double dy, double dz) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return null;
        if (dx == 0.0 && dy == 0.0 && dz == 0.0) return null;
        if (quantum == 0.0) {
            return new Key(bits(dx), bits(dy), bits(dz));
        }
        long qx = cell(dx), qy = cell(dy), qz = cell(dz);
        // Long.MIN_VALUE is the unkeyable sentinel from cell(); a real cell
        // that large is far outside any world, so treating it as unkeyable
        // only costs a recompute.
        if (qx == Long.MIN_VALUE || qy == Long.MIN_VALUE || qz == Long.MIN_VALUE) return null;
        return new Key(qx, qy, qz);
    }

    private static long bits(double v) {
        return Double.doubleToLongBits(v == 0.0 ? 0.0 : v); // fold -0.0 into 0.0
    }

    private long cell(double v) {
        double scaled = v / quantum;
        if (!Double.isFinite(scaled) || Math.abs(scaled) > 4.5e18) return Long.MIN_VALUE;
        return Math.round(scaled);
    }
}
