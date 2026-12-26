package com.arzh.vexor.feature.visual;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure text-cache key and bounded-cache logic for HUD/text batching. No
 * Minecraft classes: the client adapter supplies plain values, bakes the
 * value stored under a key (glyph quads, a vertex buffer, a width, ...),
 * and renders uncached whenever this class says "not cacheable".
 *
 * <p>Correctness rule: a cache hit must be pixel-identical to rendering
 * fresh, so {@link TextKey} carries every input that can change the baked
 * pixels — the exact text, font, colours, style flags, packed light and
 * scale. Position is deliberately absent: baked geometry is in local
 * space and the adapter translates it, so the same string at two screen
 * positions shares one entry. Anything the adapter cannot express in the
 * key (a custom shader, a per-frame effect) must bypass the cache.
 *
 * <p>Fail-open by construction: null/empty/over-long text, a missing font
 * id, a degenerate scale, and obfuscated text (its glyphs change every
 * frame, so a cached bake would freeze them) are all uncacheable, never
 * an error. The caller just renders them the vanilla way.
 *
 * <p>Bounded by construction: {@link BoundedTextCache} has a hard entry
 * cap and a hard total-weight cap with least-recently-used eviction, and
 * even a caller-supplied cap is clamped to a fixed ceiling, so no config
 * value can turn it into an unbounded cache. Note the deliberate break
 * with the draw-distance convention elsewhere in VEXOR: here a cap of
 * {@code <= 0} means "cache disabled" (render direct), never "no limit".
 */
public final class BatchingLogic {

    // Style-flag bits. Unknown bits are kept verbatim in the key, so a
    // future style can never collide with a bake made without it.
    public static final int STYLE_BOLD = 1;
    public static final int STYLE_ITALIC = 1 << 1;
    public static final int STYLE_UNDERLINE = 1 << 2;
    public static final int STYLE_STRIKETHROUGH = 1 << 3;
    /** Animated glyphs: never cacheable, see {@link #cacheable}. */
    public static final int STYLE_OBFUSCATED = 1 << 4;
    public static final int STYLE_SHADOW = 1 << 5;

    /** Longer strings render direct; they are rare and would evict all else. */
    public static final int MAX_TEXT_LENGTH = 1024;
    /** Font ids are resource locations; anything longer is not one. */
    public static final int MAX_FONT_ID_LENGTH = 256;
    /** Scales outside (0, this] are degenerate for baked text. */
    public static final float MAX_SCALE = 64.0f;

    public static final int DEFAULT_MAX_ENTRIES = 512;
    /** Default weight budget, in {@link #weightOf} units (~chars + overhead). */
    public static final int DEFAULT_MAX_WEIGHT = 256 * 1024;
    /** Ceilings no caller/config value can raise the bounds past. */
    public static final int HARD_MAX_ENTRIES = 8192;
    public static final int HARD_MAX_WEIGHT = 4 * 1024 * 1024;

    /** Per-entry weight overhead, so many tiny strings still cost budget. */
    static final int ENTRY_OVERHEAD_WEIGHT = 64;

    private BatchingLogic() {}

    /**
     * Immutable cache key: every pixel-affecting input, nothing else.
     * Two keys are equal only if a bake for one is valid for the other.
     * Construct via {@link #key} for the fail-open checks; the compact
     * constructor still rejects degenerate values so a directly built key
     * can never be silently wrong.
     *
     * @param text           exact string, formatting codes included
     * @param fontId         font resource location, e.g. {@code minecraft:default}
     * @param colorArgb      foreground colour, alpha included
     * @param backgroundArgb background colour, alpha included (0 = none)
     * @param styleFlags     {@code STYLE_*} bits, unknown bits preserved
     * @param packedLight    packed lightmap coordinates, kept exact
     * @param scale          bake scale; finite, in (0, {@link #MAX_SCALE}]
     */
    public record TextKey(String text, String fontId, int colorArgb,
                          int backgroundArgb, int styleFlags, int packedLight,
                          float scale) {
        public TextKey {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(fontId, "fontId");
            if (text.isEmpty() || text.length() > MAX_TEXT_LENGTH) {
                throw new IllegalArgumentException("text length " + text.length());
            }
            if (fontId.isBlank() || fontId.length() > MAX_FONT_ID_LENGTH) {
                throw new IllegalArgumentException("fontId");
            }
            if (!Float.isFinite(scale) || scale <= 0.0f || scale > MAX_SCALE) {
                throw new IllegalArgumentException("scale " + scale);
            }
        }
    }

    /**
     * Whether this text may be cached at all. False means render direct:
     * null/empty/over-long text, missing font, degenerate scale, or
     * obfuscated style (animated, a bake would freeze the glyphs).
     */
    public static boolean cacheable(String text, String fontId,
                                    int styleFlags, float scale) {
        return text != null && !text.isEmpty()
                && text.length() <= MAX_TEXT_LENGTH
                && fontId != null && !fontId.isBlank()
                && fontId.length() <= MAX_FONT_ID_LENGTH
                && (styleFlags & STYLE_OBFUSCATED) == 0
                && Float.isFinite(scale) && scale > 0.0f && scale <= MAX_SCALE;
    }

    /**
     * Fail-open key factory: empty when {@link #cacheable} is false, so
     * the render path never has to catch an exception to draw text.
     */
    public static Optional<TextKey> key(String text, String fontId,
                                        int colorArgb, int backgroundArgb,
                                        int styleFlags, int packedLight,
                                        float scale) {
        if (!cacheable(text, fontId, styleFlags, scale)) return Optional.empty();
        return Optional.of(new TextKey(text, fontId, colorArgb, backgroundArgb,
                styleFlags, packedLight, scale));
    }

    /** Weight charged against the cache budget for one entry. */
    public static int weightOf(TextKey key) {
        if (key == null) return 0;
        return ENTRY_OVERHEAD_WEIGHT + key.text().length() + key.fontId().length();
    }

    /** Entry cap actually used: {@code <= 0} disables, huge values clamp. */
    public static int clampMaxEntries(int maxEntries) {
        if (maxEntries <= 0) return 0;
        return Math.min(maxEntries, HARD_MAX_ENTRIES);
    }

    /** Weight cap actually used: {@code <= 0} disables, huge values clamp. */
    public static int clampMaxWeight(int maxWeight) {
        if (maxWeight <= 0) return 0;
        return Math.min(maxWeight, HARD_MAX_WEIGHT);
    }

    /**
     * Bounded LRU cache from {@link TextKey} to an adapter-owned bake.
     *
     * <p>Both bounds always hold after every {@link #put}: at most
     * {@code maxEntries} entries and at most {@code maxWeight} total
     * {@link #weightOf} weight, evicting least-recently-used first (a
     * {@link #get} counts as use; {@link #peek} does not). A single entry
     * heavier than the whole weight budget is refused rather than stored,
     * so one huge string cannot flush the cache. A disabled cache
     * (either cap {@code <= 0}) stores nothing and always misses.
     *
     * <p>Generation: font/resource reloads can invalidate every bake at
     * once (new glyph atlas, new font). Pass the adapter's reload
     * generation to {@link #get(TextKey, long)} /
     * {@link #put(TextKey, Object, long)} and a changed generation clears
     * the cache before the access, so a stale bake is never served even
     * if the adapter forgets an explicit {@link #clear()}.
     *
     * <p>Not thread-safe: render-thread only, like the batching it feeds.
     * Values are opaque here; if a bake owns GPU resources the adapter
     * must dispose of evicted/cleared values itself — this class only
     * drops references.
     */
    public static final class BoundedTextCache<V> {
        private final int maxEntries;
        private final int maxWeight;
        // Access-ordered: iteration runs least- to most-recently-used.
        private final LinkedHashMap<TextKey, V> entries =
                new LinkedHashMap<>(64, 0.75f, true);
        private int totalWeight;
        private long generation;
        private long hits;
        private long misses;
        private long evictions;

        public BoundedTextCache(int maxEntries, int maxWeight) {
            this.maxEntries = clampMaxEntries(maxEntries);
            this.maxWeight = clampMaxWeight(maxWeight);
        }

        /** Cache with {@link #DEFAULT_MAX_ENTRIES} / {@link #DEFAULT_MAX_WEIGHT}. */
        public BoundedTextCache() {
            this(DEFAULT_MAX_ENTRIES, DEFAULT_MAX_WEIGHT);
        }

        public boolean enabled() {
            return maxEntries > 0 && maxWeight > 0;
        }

        /** Cached bake or null on a miss; a hit refreshes recency. */
        public V get(TextKey key) {
            if (!enabled() || key == null) return null;
            V value = entries.get(key);
            if (value == null) misses++; else hits++;
            return value;
        }

        /** {@link #get} after clearing if the reload generation changed. */
        public V get(TextKey key, long generation) {
            advanceGeneration(generation);
            return get(key);
        }

        /**
         * Like {@link #get} but does not refresh recency or count stats.
         * O(size); for diagnostics/tests, not the render path.
         */
        public V peek(TextKey key) {
            if (!enabled() || key == null) return null;
            // entrySet iteration does not disturb access order, unlike get.
            for (Map.Entry<TextKey, V> e : entries.entrySet()) {
                if (e.getKey().equals(key)) return e.getValue();
            }
            return null;
        }

        /**
         * Store a bake, evicting LRU entries until both bounds hold.
         *
         * @return false when nothing was stored: cache disabled, null
         *         key/value, or the entry alone exceeds the weight budget
         *         (render that text direct instead)
         */
        public boolean put(TextKey key, V value) {
            if (!enabled() || key == null || value == null) return false;
            int weight = weightOf(key);
            if (weight > maxWeight) return false;
            V previous = entries.put(key, value);
            if (previous == null) totalWeight += weight;
            evictDownToBounds();
            return entries.containsKey(key);
        }

        /** {@link #put} after clearing if the reload generation changed. */
        public boolean put(TextKey key, V value, long generation) {
            advanceGeneration(generation);
            return put(key, value);
        }

        /** Drop one entry; returns the bake that was stored, or null. */
        public V remove(TextKey key) {
            if (key == null) return null;
            V previous = entries.remove(key);
            if (previous != null) totalWeight -= weightOf(key);
            return previous;
        }

        /** Drop everything (reload, disconnect, feature toggled off). */
        public void clear() {
            entries.clear();
            totalWeight = 0;
        }

        /**
         * Adopt a new reload generation, clearing stale bakes.
         *
         * @return true if the generation changed and the cache was cleared
         */
        public boolean advanceGeneration(long generation) {
            if (generation == this.generation) return false;
            this.generation = generation;
            clear();
            return true;
        }

        private void evictDownToBounds() {
            Iterator<Map.Entry<TextKey, V>> it = entries.entrySet().iterator();
            while ((entries.size() > maxEntries || totalWeight > maxWeight)
                    && it.hasNext()) {
                Map.Entry<TextKey, V> eldest = it.next();
                totalWeight -= weightOf(eldest.getKey());
                it.remove();
                evictions++;
            }
        }

        public int size() { return entries.size(); }
        public int totalWeight() { return totalWeight; }
        public int maxEntries() { return maxEntries; }
        public int maxWeight() { return maxWeight; }
        public long generation() { return generation; }
        public long hits() { return hits; }
        public long misses() { return misses; }
        public long evictions() { return evictions; }
    }
}
