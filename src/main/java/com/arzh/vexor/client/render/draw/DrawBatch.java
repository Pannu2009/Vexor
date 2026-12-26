package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * One frame's worth of terrain draw work, ordered for the pipeline.
 *
 * <p>Ordering rule (first principles, see design note): opaque first,
 * cutout second — both write depth — translucent last, because blending
 * needs opaque depth already present. The sort is stable, so within a
 * surface kind the caller's order (typically bake/visibility order, which
 * keeps arena access local) is preserved. Adjacent entries of the same
 * section and kind whose arena ranges touch are merged into a single draw
 * range, cutting draw-call count without changing what is drawn. Merging
 * never crosses a section boundary: vertices are model-local, so a range
 * spanning two sections could only carry one section's origin uniform and
 * would misplace the other section's geometry.
 */
public final class DrawBatch {

    /**
     * A run of quads in the arena belonging to one section and surface kind.
     * {@code arenaOffsetBytes} must be quad-aligned in the vertex format.
     */
    public record DrawEntry(
            SectionAddress section,
            SurfaceKind kind,
            int arenaOffsetBytes,
            int quadCount) {

        public DrawEntry {
            Objects.requireNonNull(section, "section");
            Objects.requireNonNull(kind, "kind");
            if (arenaOffsetBytes < 0 || arenaOffsetBytes % QuadVertexLayout.QUAD_BYTES != 0) {
                throw new IllegalArgumentException(
                        "arena offset must be quad-aligned, got " + arenaOffsetBytes);
            }
            if (quadCount <= 0) {
                throw new IllegalArgumentException("quadCount must be positive");
            }
        }

        public int byteSize() {
            return quadCount * QuadVertexLayout.QUAD_BYTES;
        }

        public int endOffsetBytes() {
            return arenaOffsetBytes + byteSize();
        }

        public int firstVertex() {
            return arenaOffsetBytes / QuadVertexLayout.STRIDE_BYTES;
        }
    }

    /**
     * A merged, ready-to-issue draw range. Always belongs to exactly one
     * section, so the caller can set that section's origin uniform once for
     * the whole range.
     */
    public record DrawRange(
            SectionAddress section, SurfaceKind kind, int firstVertex, int quadCount) {

        public DrawRange {
            Objects.requireNonNull(section, "section");
            Objects.requireNonNull(kind, "kind");
            if (firstVertex < 0 || quadCount <= 0) {
                throw new IllegalArgumentException(
                        "range needs firstVertex >= 0 and quadCount > 0, got "
                                + firstVertex + "/" + quadCount);
            }
        }
    }

    private final List<DrawEntry> entries = new ArrayList<>();

    public void add(DrawEntry entry) {
        entries.add(Objects.requireNonNull(entry, "entry"));
    }

    public void clear() {
        entries.clear();
    }

    public int entryCount() {
        return entries.size();
    }

    public long totalQuads() {
        long total = 0;
        for (DrawEntry entry : entries) {
            total += entry.quadCount();
        }
        return total;
    }

    /**
     * Entries in draw order: opaque, cutout, translucent; stable within a
     * kind. Returns a fresh list; the batch itself is unchanged.
     */
    public List<DrawEntry> orderedEntries() {
        List<DrawEntry> ordered = new ArrayList<>(entries);
        // List.sort is stable, which is exactly the within-kind guarantee.
        ordered.sort(Comparator.comparingInt(entry -> passRank(entry.kind())));
        return ordered;
    }

    /**
     * Ordered entries with adjacent contiguous ranges merged. Merging
     * requires the same section, the same surface kind, and touching arena
     * ranges. It never crosses a section boundary — a merged range carries
     * one section's origin, and vertices are model-local, so merging across
     * sections would draw one section's geometry at the other's origin —
     * and never crosses a kind boundary, so pass state changes stay exactly
     * where the ordering rule puts them.
     */
    public List<DrawRange> mergedRanges() {
        List<DrawRange> ranges = new ArrayList<>();
        for (DrawEntry entry : orderedEntries()) {
            int lastIndex = ranges.size() - 1;
            if (lastIndex >= 0) {
                DrawRange last = ranges.get(lastIndex);
                int lastEndVertex = last.firstVertex() + last.quadCount() * 4;
                if (last.section().equals(entry.section())
                        && last.kind() == entry.kind()
                        && lastEndVertex == entry.firstVertex()) {
                    ranges.set(lastIndex, new DrawRange(
                            last.section(), last.kind(),
                            last.firstVertex(), last.quadCount() + entry.quadCount()));
                    continue;
                }
            }
            ranges.add(new DrawRange(
                    entry.section(), entry.kind(), entry.firstVertex(), entry.quadCount()));
        }
        return ranges;
    }

    /** VEXOR pass ranks: depth-writing kinds before blending kinds. */
    static int passRank(SurfaceKind kind) {
        return switch (kind) {
            case OPAQUE -> 0;
            case CUTOUT -> 1;
            case TRANSLUCENT -> 2;
        };
    }
}
