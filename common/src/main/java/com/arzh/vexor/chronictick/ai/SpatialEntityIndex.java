package com.arzh.vexor.chronictick.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;

/**
 * Section-bucketed entity storage for spatial queries (spec section 5.3):
 * "entities in this box" and "nearest entity" without scanning everything.
 *
 * <p>Parity rules baked into this implementation:
 * <ul>
 *   <li>Box queries are inclusive: an entity whose bounds merely touch a
 *       box face is included.</li>
 *   <li>Results are returned in insertion-sequence order, matching a
 *       brute-force scan over entities in the order they were added, so
 *       first-hit selection cannot change. Updating an entity's position
 *       keeps its original sequence.</li>
 *   <li>Nearest uses exact squared distance to the entity position, the
 *       radius is inclusive, and ties go to the earliest sequence.</li>
 *   <li>Very large query boxes fall back to scanning all entries rather
 *       than enumerating an unbounded number of sections; the result set
 *       and order are identical either way.</li>
 * </ul>
 *
 * <p>One index per dimension. Not thread-safe; entity ticking is a
 * single-threaded phase and callers must keep it that way.
 */
public final class SpatialEntityIndex {

    static final int MAX_SECTIONS_PER_QUERY = 8192;

    private static final class Entry {
        final long id;
        final long sequence;
        double x;
        double y;
        double z;
        double width;
        double height;
        SectionKey section;

        Entry(long id, long sequence, double x, double y, double z, double width, double height) {
            this.id = id;
            this.sequence = sequence;
            this.x = x;
            this.y = y;
            this.z = z;
            this.width = width;
            this.height = height;
            this.section = SectionKey.ofPosition(x, y, z);
        }

        Bounds3 bounds() {
            return Bounds3.aroundEntity(x, y, z, width, height);
        }
    }

    private final Map<Long, Entry> byId = new HashMap<>();
    private final Map<SectionKey, List<Entry>> bySection = new HashMap<>();
    private long nextSequence;
    private int oversizedCount;

    /**
     * Adds an entity, or moves/resizes it if the id is already present.
     * An update keeps the entity's original insertion sequence.
     */
    public void upsert(long id, double x, double y, double z, double width, double height) {
        // Validate before mutating anything.
        Bounds3.aroundEntity(x, y, z, width, height);
        SectionKey newSection = SectionKey.ofPosition(x, y, z);

        Entry entry = byId.get(id);
        if (entry == null) {
            entry = new Entry(id, nextSequence++, x, y, z, width, height);
            if (isOversized(width, height)) {
                oversizedCount++;
            }
            byId.put(id, entry);
            bySection.computeIfAbsent(entry.section, key -> new ArrayList<>()).add(entry);
            return;
        }

        if (!newSection.equals(entry.section)) {
            removeFromSection(entry);
            entry.section = newSection;
            bySection.computeIfAbsent(newSection, key -> new ArrayList<>()).add(entry);
        }
        boolean wasOversized = isOversized(entry.width, entry.height);
        boolean nowOversized = isOversized(width, height);
        if (wasOversized != nowOversized) {
            oversizedCount += nowOversized ? 1 : -1;
        }
        entry.x = x;
        entry.y = y;
        entry.z = z;
        entry.width = width;
        entry.height = height;
    }

    public boolean remove(long id) {
        Entry entry = byId.remove(id);
        if (entry == null) {
            return false;
        }
        if (isOversized(entry.width, entry.height)) {
            oversizedCount--;
        }
        removeFromSection(entry);
        return true;
    }

    private void removeFromSection(Entry entry) {
        List<Entry> bucket = bySection.get(entry.section);
        if (bucket != null) {
            bucket.remove(entry);
            if (bucket.isEmpty()) {
                bySection.remove(entry.section);
            }
        }
    }

    public boolean contains(long id) {
        return byId.containsKey(id);
    }

    public int size() {
        return byId.size();
    }

    public void clear() {
        byId.clear();
        bySection.clear();
        nextSequence = 0L;
        oversizedCount = 0;
    }

    /**
     * Ids of entities whose bounds touch or overlap {@code box}, in
     * insertion-sequence order.
     */
    public List<Long> queryBox(Bounds3 box) {
        Objects.requireNonNull(box, "box");
        List<Entry> matches = new ArrayList<>();
        for (Entry entry : candidatesFor(box)) {
            if (entry.bounds().touchesOrOverlaps(box)) {
                matches.add(entry);
            }
        }
        matches.sort((a, b) -> Long.compare(a.sequence, b.sequence));
        List<Long> ids = new ArrayList<>(matches.size());
        for (Entry entry : matches) {
            ids.add(entry.id);
        }
        return ids;
    }

    /**
     * Nearest entity position within {@code maxRadius} (inclusive), or empty.
     * {@code excludedId} is skipped, for "nearest other entity" queries;
     * pass an id that cannot exist to exclude nothing.
     */
    public OptionalLong nearest(double x, double y, double z, double maxRadius, long excludedId) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(maxRadius) || maxRadius < 0.0) {
            throw new IllegalArgumentException("nearest query must be finite with non-negative radius");
        }
        Bounds3 searchBox = new Bounds3(
                x - maxRadius, y - maxRadius, z - maxRadius,
                x + maxRadius, y + maxRadius, z + maxRadius);
        double radiusSquared = maxRadius * maxRadius;

        Entry best = null;
        double bestDistanceSquared = 0.0;
        for (Entry entry : candidatesFor(searchBox)) {
            if (entry.id == excludedId) {
                continue;
            }
            double dx = entry.x - x;
            double dy = entry.y - y;
            double dz = entry.z - z;
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            if (distanceSquared > radiusSquared) {
                continue;
            }
            if (best == null
                    || distanceSquared < bestDistanceSquared
                    || (distanceSquared == bestDistanceSquared && entry.sequence < best.sequence)) {
                best = entry;
                bestDistanceSquared = distanceSquared;
            }
        }
        return best == null ? OptionalLong.empty() : OptionalLong.of(best.id);
    }

    /**
     * Entries that could possibly match: those in sections overlapping the
     * box, expanded by nothing — an entity is bucketed by its position, so
     * the candidate box is grown by two sections on every side, which covers
     * every entity at most two sections wide/tall; larger entities are
     * handled by falling back to a full scan.
     */
    private List<Entry> candidatesFor(Bounds3 box) {
        if (hasOversizedEntity()) {
            return new ArrayList<>(byId.values());
        }
        // Grow by two sections: a non-oversized entity is at most two
        // sections tall, so its position can sit up to that far below a box
        // its bounds still touch, and at most one section sideways.
        double grow = 2.0 * SectionKey.SECTION_SIZE;
        Bounds3 grown = box.expand(grow, grow, grow);
        int minSx = sectionOf(grown.minX());
        int maxSx = sectionOf(grown.maxX());
        int minSy = sectionOf(grown.minY());
        int maxSy = sectionOf(grown.maxY());
        int minSz = sectionOf(grown.minZ());
        int maxSz = sectionOf(grown.maxZ());
        long sectionCount = (long) (maxSx - minSx + 1) * (maxSy - minSy + 1) * (maxSz - minSz + 1);
        if (sectionCount <= 0 || sectionCount > MAX_SECTIONS_PER_QUERY) {
            return new ArrayList<>(byId.values());
        }
        List<Entry> candidates = new ArrayList<>();
        for (int sx = minSx; sx <= maxSx; sx++) {
            for (int sy = minSy; sy <= maxSy; sy++) {
                for (int sz = minSz; sz <= maxSz; sz++) {
                    List<Entry> bucket = bySection.get(new SectionKey(sx, sy, sz));
                    if (bucket != null) {
                        candidates.addAll(bucket);
                    }
                }
            }
        }
        return candidates;
    }

    private boolean hasOversizedEntity() {
        // Maintained as a counter on every upsert/remove, so checking it
        // here is O(1). An entity at most two sections wide/tall has bounds
        // reaching at most one section beyond its position section on each
        // side, which the grown candidate box covers; anything larger
        // forces the exact full-scan fallback.
        return oversizedCount > 0;
    }

    private static boolean isOversized(double width, double height) {
        return width > 2.0 * SectionKey.SECTION_SIZE
                || height > 2.0 * SectionKey.SECTION_SIZE;
    }

    private static int sectionOf(double coordinate) {
        return Math.floorDiv(SectionKey.floorToInt(coordinate), SectionKey.SECTION_SIZE);
    }
}
