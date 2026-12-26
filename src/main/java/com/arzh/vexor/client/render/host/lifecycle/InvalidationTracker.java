package com.arzh.vexor.client.render.host.lifecycle;

import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Dirty-section tracking with per-section generation counters.
 *
 * <p>A block change dirties its containing section, plus the neighbouring
 * section on any axis where the block sits on the shared border (local
 * coordinate 0 or 15) — only border blocks change faces a neighbour
 * draws. Edge/corner blocks therefore dirty 4 / 8 sections, a centre
 * block 1, a face block 2; never the full 27-section cube.
 *
 * <p>The dirty set coalesces: marking an already-dirty section again
 * does not grow it. {@link #drainDirty()} hands the render side a
 * snapshot and clears the set, so sections dirtied during the drain's
 * processing are not lost.
 *
 * <p>Generations drop stale bake outcomes. Every invalidation bumps the
 * section's counter; a bake captures {@link #generationOf} when it is
 * submitted (which also registers the section, so a later chunk unload
 * can tombstone it) and its outcome is current only while
 * {@link #isCurrent} still holds. A dimension change folds a fresh epoch
 * into every token, so outcomes from the old dimension can never compare
 * current again — even for a section re-dirtied the same number of times
 * in the new dimension.
 *
 * <p>Thread-safe: block changes may arrive off the render thread while
 * the render thread drains.
 */
public final class InvalidationTracker {

    /** Low bits of a token hold the per-section counter; high bits the epoch. */
    private static final int COUNTER_BITS = 48;
    private static final long COUNTER_MASK = (1L << COUNTER_BITS) - 1L;

    private final Object lock = new Object();
    private final Set<SectionAddress> dirty = new LinkedHashSet<>();
    private final Map<SectionAddress, Long> counters = new HashMap<>();
    private long dimensionEpoch;
    private String dimensionId;

    public InvalidationTracker() {
        this(null);
    }

    public InvalidationTracker(String initialDimensionId) {
        this.dimensionId = initialDimensionId;
    }

    /**
     * Mark every section affected by a block change.
     *
     * @return how many sections the change affects (1, 2, 4, or 8),
     *         whether or not they were already dirty
     */
    public int markBlockChanged(int blockX, int blockY, int blockZ) {
        SectionAddress home = SectionAddress.ofBlock(blockX, blockY, blockZ);
        int[] dx = borderOffsets(Math.floorMod(blockX, SectionAddress.SECTION_SIZE));
        int[] dy = borderOffsets(Math.floorMod(blockY, SectionAddress.SECTION_SIZE));
        int[] dz = borderOffsets(Math.floorMod(blockZ, SectionAddress.SECTION_SIZE));
        synchronized (lock) {
            int affected = 0;
            for (int ox : dx) {
                for (int oy : dy) {
                    for (int oz : dz) {
                        markLocked(new SectionAddress(
                                home.sx() + ox, home.sy() + oy, home.sz() + oz));
                        affected++;
                    }
                }
            }
            return affected;
        }
    }

    /** Mark one section dirty (lighting change, explicit rebake, ...). */
    public void markSectionDirty(SectionAddress section) {
        Objects.requireNonNull(section, "section");
        synchronized (lock) {
            markLocked(section);
        }
    }

    public void markSectionsDirty(Collection<SectionAddress> sections) {
        Objects.requireNonNull(sections, "sections");
        synchronized (lock) {
            for (SectionAddress section : sections) {
                markLocked(Objects.requireNonNull(section, "section"));
            }
        }
    }

    private void markLocked(SectionAddress section) {
        dirty.add(section); // set semantics: repeats coalesce
        counters.merge(section, 1L, Long::sum); // but generation still moves
    }

    private static int[] borderOffsets(int local) {
        if (local == 0) {
            return new int[]{0, -1};
        }
        if (local == SectionAddress.SECTION_SIZE - 1) {
            return new int[]{0, 1};
        }
        return new int[]{0};
    }

    public boolean isDirty(SectionAddress section) {
        synchronized (lock) {
            return dirty.contains(section);
        }
    }

    public int dirtyCount() {
        synchronized (lock) {
            return dirty.size();
        }
    }

    /** Copy of the dirty set, without clearing it. */
    public Set<SectionAddress> snapshotDirty() {
        synchronized (lock) {
            return Set.copyOf(dirty);
        }
    }

    /** Snapshot of the dirty set; the tracker forgets those sections. */
    public Set<SectionAddress> drainDirty() {
        synchronized (lock) {
            Set<SectionAddress> drained = Set.copyOf(dirty);
            dirty.clear();
            return drained;
        }
    }

    /**
     * Current generation token for a section. Capture at bake submission;
     * also registers the section so unload/dimension handling can
     * invalidate the token later.
     */
    public long generationOf(SectionAddress section) {
        Objects.requireNonNull(section, "section");
        synchronized (lock) {
            long counter = counters.computeIfAbsent(section, s -> 0L);
            return tokenLocked(counter);
        }
    }

    /** True if no invalidation has touched the section since the token. */
    public boolean isCurrent(SectionAddress section, long generationToken) {
        return generationOf(section) == generationToken;
    }

    private long tokenLocked(long counter) {
        return (dimensionEpoch << COUNTER_BITS) | (counter & COUNTER_MASK);
    }

    /**
     * Drop one section (chunk unload / vault eviction): it leaves the
     * dirty set and its generation bumps, so any in-flight bake outcome
     * for it is stale on arrival. The counter is retained as a tombstone.
     */
    public void dropSection(SectionAddress section) {
        Objects.requireNonNull(section, "section");
        synchronized (lock) {
            dirty.remove(section);
            counters.merge(section, 1L, Long::sum);
        }
    }

    /**
     * Drop a whole chunk column (every known section with this chunk
     * x/z, any y). Sections never registered via {@link #generationOf}
     * or a mark have no in-flight outcome to stale, so there is nothing
     * to tombstone for them.
     *
     * @return how many known sections were dropped
     */
    public int dropChunk(int chunkX, int chunkZ) {
        synchronized (lock) {
            Set<SectionAddress> known = new HashSet<>(counters.keySet());
            known.addAll(dirty);
            int dropped = 0;
            for (SectionAddress section : known) {
                if (section.sx() == chunkX && section.sz() == chunkZ) {
                    dirty.remove(section);
                    counters.merge(section, 1L, Long::sum);
                    dropped++;
                }
            }
            return dropped;
        }
    }

    /**
     * Dimension change: clear every dirty section and invalidate every
     * outstanding generation token via a fresh epoch. A no-op (returning
     * false) if the id is unchanged.
     */
    public boolean onDimensionChange(String newDimensionId) {
        synchronized (lock) {
            if (Objects.equals(dimensionId, newDimensionId)) {
                return false;
            }
            dimensionId = newDimensionId;
            clearAllLocked();
            return true;
        }
    }

    /** Clear all dirty state and invalidate all tokens (world reload). */
    public void clearAll() {
        synchronized (lock) {
            clearAllLocked();
        }
    }

    private void clearAllLocked() {
        dirty.clear();
        counters.clear();
        dimensionEpoch++; // old tokens can never match again
    }

    public String dimensionId() {
        synchronized (lock) {
            return dimensionId;
        }
    }
}
