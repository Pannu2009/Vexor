package com.arzh.chronicx.lanec.visible;

import java.util.*;

/**
 * Immutable set of sections to draw this frame, ordered near-to-far.
 * Duplicate keys merge (layer masks OR-ed, quad counts summed, nearest
 * distance kept) so a section reported by two passes is drawn once.
 */
public final class VisibleSet {
    public static final int LAYER_SOLID = 1, LAYER_CUTOUT = 2, LAYER_TRANSLUCENT = 4;
    public static final int ALL_LAYERS = LAYER_SOLID | LAYER_CUTOUT | LAYER_TRANSLUCENT;

    public record Entry(SectionKey key, int layerMask, int quadCount, long distanceSq) {
        public Entry {
            Objects.requireNonNull(key);
            layerMask &= ALL_LAYERS;
            if (quadCount < 0) throw new IllegalArgumentException("quadCount<0");
            if (distanceSq < 0) throw new IllegalArgumentException("distanceSq<0");
        }
        public boolean hasLayer(int layer) { return (layerMask & layer) != 0; }
    }

    private final List<Entry> entries;          // near-to-far
    private final Map<SectionKey, Entry> byKey;

    private VisibleSet(List<Entry> sorted) {
        this.entries = List.copyOf(sorted);
        Map<SectionKey, Entry> m = new HashMap<>();
        for (Entry e : sorted) m.put(e.key(), e);
        this.byKey = Map.copyOf(m);
    }

    public static VisibleSet empty() { return new VisibleSet(List.of()); }

    public static VisibleSet of(Collection<Entry> raw) {
        Map<SectionKey, Entry> merged = new HashMap<>();
        for (Entry e : raw) {
            merged.merge(e.key(), e, (a, b) -> new Entry(a.key(),
                    a.layerMask() | b.layerMask(),
                    a.quadCount() + b.quadCount(),
                    Math.min(a.distanceSq(), b.distanceSq())));
        }
        List<Entry> list = new ArrayList<>(merged.values());
        list.sort(Comparator.comparingLong(Entry::distanceSq).thenComparing(Entry::key));
        return new VisibleSet(list);
    }

    public List<Entry> entries() { return entries; }
    public int size() { return entries.size(); }
    public boolean isEmpty() { return entries.isEmpty(); }
    public boolean contains(SectionKey k) { return byKey.containsKey(k); }
    public Optional<Entry> get(SectionKey k) { return Optional.ofNullable(byKey.get(k)); }
    public Set<SectionKey> keys() { return byKey.keySet(); }

    public int countWithLayer(int layer) {
        int n = 0; for (Entry e : entries) if (e.hasLayer(layer)) n++; return n;
    }
    public long totalQuads() { long n = 0; for (Entry e : entries) n += e.quadCount(); return n; }
    /** Sections with geometry in any layer (mask 0 = placeholder, not drawn). */
    public int drawableCount() {
        int n = 0; for (Entry e : entries) if (e.layerMask() != 0 && e.quadCount() > 0) n++; return n;
    }
}
