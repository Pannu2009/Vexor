package com.arzh.vexor.chronictick.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks world sections that changed and still need downstream work
 * (re-meshing, re-lighting, re-saving — the tracker does not care which).
 *
 * <p>Own design notes:
 * <ul>
 *   <li>Repeated marks on the same section coalesce: flags are OR-ed
 *       together and a version counter bumps, so ten edits in one tick
 *       become one unit of work that knows it is the newest state. A
 *       consumer can compare the version it processed against
 *       {@link #versionOf} to notice edits that landed while it worked.</li>
 *   <li>Draining is budgeted by count and ordered by urgency: sections
 *       waiting longest and sections nearest the viewer go first, so a
 *       burst of edits rebuilds what the player can see before far-off
 *       sections, without old sections waiting forever.</li>
 *   <li>Section size is configurable; block coordinates convert with floor
 *       division so negative coordinates map correctly.</li>
 * </ul>
 *
 * <p>Not thread-safe: intended for the single ticking thread.
 */
public final class DirtySectionTracker {

    /** Suggested flag bits; callers may define their own above these. */
    public static final int FLAG_GEOMETRY = 1;
    public static final int FLAG_LIGHT = 1 << 1;
    public static final int FLAG_BLOCK_DATA = 1 << 2;
    public static final int FLAG_ALL = FLAG_GEOMETRY | FLAG_LIGHT | FLAG_BLOCK_DATA;

    /** Integer section coordinates. */
    public record SectionPos(int x, int y, int z) {
        public SectionPos offset(int dx, int dy, int dz) {
            return new SectionPos(x + dx, y + dy, z + dz);
        }
    }

    /** One drained unit of work. */
    public record DirtySection(SectionPos pos, int flags, long version, long ageTicks) {
    }

    private static final class Mark {
        private int flags;
        private long version;
        private final long firstDirtyTick;
        private long lastDirtyTick;

        Mark(int flags, long tick) {
            this.flags = flags;
            this.version = 1L;
            this.firstDirtyTick = tick;
            this.lastDirtyTick = tick;
        }
    }

    private final int sectionSize;
    private final Map<SectionPos, Mark> dirty = new HashMap<>();
    private long currentTick;

    /** Tracker with the conventional 16-block section size. */
    public DirtySectionTracker() {
        this(16);
    }

    public DirtySectionTracker(int sectionSize) {
        if (sectionSize <= 0) {
            throw new IllegalArgumentException("sectionSize must be > 0: " + sectionSize);
        }
        this.sectionSize = sectionSize;
    }

    public int sectionSize() {
        return sectionSize;
    }

    public long currentTick() {
        return currentTick;
    }

    /** Advances the tracker's notion of time; call once per tick. */
    public void advanceTick() {
        currentTick++;
    }

    /** Section containing a block coordinate. */
    public SectionPos sectionOf(int blockX, int blockY, int blockZ) {
        return new SectionPos(
                Math.floorDiv(blockX, sectionSize),
                Math.floorDiv(blockY, sectionSize),
                Math.floorDiv(blockZ, sectionSize));
    }

    /** Marks a section dirty, coalescing with any mark already pending. */
    public void mark(SectionPos pos, int flags) {
        if (pos == null) {
            throw new IllegalArgumentException("pos must not be null");
        }
        if (flags == 0) {
            return;
        }
        Mark mark = dirty.get(pos);
        if (mark == null) {
            dirty.put(pos, new Mark(flags, currentTick));
        } else {
            mark.flags |= flags;
            mark.version++;
            mark.lastDirtyTick = currentTick;
        }
    }

    public void markBlock(int blockX, int blockY, int blockZ, int flags) {
        mark(sectionOf(blockX, blockY, blockZ), flags);
    }

    /**
     * Marks a section and its six face neighbours — for edits whose effect
     * (light, connected textures, fluids) can spill across a border.
     */
    public void markWithNeighbours(SectionPos pos, int flags) {
        mark(pos, flags);
        mark(pos.offset(1, 0, 0), flags);
        mark(pos.offset(-1, 0, 0), flags);
        mark(pos.offset(0, 1, 0), flags);
        mark(pos.offset(0, -1, 0), flags);
        mark(pos.offset(0, 0, 1), flags);
        mark(pos.offset(0, 0, -1), flags);
    }

    /** Marks every section overlapped by an inclusive block box. */
    public void markBlockBox(int minX, int minY, int minZ,
                             int maxX, int maxY, int maxZ, int flags) {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("box min must be <= max on every axis");
        }
        SectionPos lo = sectionOf(minX, minY, minZ);
        SectionPos hi = sectionOf(maxX, maxY, maxZ);
        for (int x = lo.x(); x <= hi.x(); x++) {
            for (int y = lo.y(); y <= hi.y(); y++) {
                for (int z = lo.z(); z <= hi.z(); z++) {
                    mark(new SectionPos(x, y, z), flags);
                }
            }
        }
    }

    public boolean isDirty(SectionPos pos) {
        return dirty.containsKey(pos);
    }

    /** Pending flags for a section, or 0 if clean. */
    public int flagsOf(SectionPos pos) {
        Mark mark = dirty.get(pos);
        return mark == null ? 0 : mark.flags;
    }

    /** Coalesced-edit version for a section, or 0 if clean. */
    public long versionOf(SectionPos pos) {
        Mark mark = dirty.get(pos);
        return mark == null ? 0L : mark.version;
    }

    public int size() {
        return dirty.size();
    }

    public boolean isEmpty() {
        return dirty.isEmpty();
    }

    /** Drops one pending mark without processing it. @return true if present */
    public boolean clear(SectionPos pos) {
        return dirty.remove(pos) != null;
    }

    public void clearAll() {
        dirty.clear();
    }

    /**
     * Removes and returns up to {@code maxSections} pending sections,
     * oldest-waiting first. Use the viewer overload to favour nearby work.
     */
    public List<DirtySection> drain(int maxSections) {
        return drain(maxSections, null);
    }

    /**
     * Removes and returns up to {@code maxSections} pending sections.
     *
     * <p>Order: a section's score is its age in ticks minus a distance
     * penalty (in section units, from {@code viewerSection}); higher score
     * drains first. Age therefore always wins eventually, while fresh
     * edits near the viewer jump ahead of fresh edits far away. Ties break
     * by position so drain order is deterministic.
     *
     * @param viewerSection section the viewer is in, or {@code null} for
     *                      pure oldest-first
     */
    public List<DirtySection> drain(int maxSections, SectionPos viewerSection) {
        if (maxSections < 0) {
            throw new IllegalArgumentException("maxSections must be >= 0");
        }
        if (maxSections == 0 || dirty.isEmpty()) {
            return List.of();
        }
        List<DirtySection> sorted = new ArrayList<>(dirty.size());
        for (Map.Entry<SectionPos, Mark> e : dirty.entrySet()) {
            Mark m = e.getValue();
            sorted.add(new DirtySection(e.getKey(), m.flags, m.version,
                    currentTick - m.firstDirtyTick));
        }
        sorted.sort(Comparator
                .comparingDouble((DirtySection s) -> score(s, viewerSection)).reversed()
                .thenComparingInt(s -> s.pos().x())
                .thenComparingInt(s -> s.pos().y())
                .thenComparingInt(s -> s.pos().z()));

        int take = Math.min(maxSections, sorted.size());
        List<DirtySection> out = new ArrayList<>(sorted.subList(0, take));
        for (DirtySection s : out) {
            dirty.remove(s.pos());
        }
        return out;
    }

    private double score(DirtySection section, SectionPos viewer) {
        double score = section.ageTicks();
        if (viewer != null) {
            double dx = section.pos().x() - viewer.x();
            double dy = section.pos().y() - viewer.y();
            double dz = section.pos().z() - viewer.z();
            score -= Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return score;
    }
}
