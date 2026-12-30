package com.arzh.vexor.chronicx.host.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Which sections a change invalidates (spec section 3.2).
 *
 * <p>Meshing samples a 1-block shell around a section (spec 3.4), so a
 * changed block belongs to the shell of a neighbouring section exactly
 * when it sits on that neighbour's border: local coordinate 0 also feeds
 * the section at -1 on that axis, local 15 also feeds +1. That gives at
 * most 8 sections for a corner block, 1 for an interior block. The full
 * 3x3x3 neighbourhood is also offered for changes whose reach is not
 * provably one block (light propagation, unknown mod behaviour); spec 3.2
 * explicitly allows it as correct-but-more-work.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 3.2, 3.4.
 * Clean-room: spec + arithmetic only.
 */
public final class Invalidation {

    private Invalidation() {
    }

    /** Precise border invalidation for one changed block: 1 to 8 sections. */
    public static List<SectionKey> forBlockChange(int blockX, int blockY, int blockZ) {
        int[] xs = axisSections(blockX);
        int[] ys = axisSections(blockY);
        int[] zs = axisSections(blockZ);
        List<SectionKey> out = new ArrayList<>(xs.length * ys.length * zs.length);
        for (int x : xs) {
            for (int y : ys) {
                for (int z : zs) {
                    out.add(new SectionKey(x, y, z));
                }
            }
        }
        return out;
    }

    private static int[] axisSections(int blockCoord) {
        int section = Math.floorDiv(blockCoord, SectionKey.SIZE);
        int local = Math.floorMod(blockCoord, SectionKey.SIZE);
        if (local == 0) {
            return new int[]{section - 1, section};
        }
        if (local == SectionKey.SIZE - 1) {
            return new int[]{section, section + 1};
        }
        return new int[]{section};
    }

    /** Conservative 3x3x3 neighbourhood around a section (27 sections). */
    public static List<SectionKey> neighbourhood3x3x3(SectionKey centre) {
        List<SectionKey> out = new ArrayList<>(27);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    out.add(centre.offset(dx, dy, dz));
                }
            }
        }
        return out;
    }

    /**
     * Sections in a chunk column between two section heights inclusive,
     * for chunk load/unload. Heights come from the level's public height
     * accessors in the adapter; this core stays game-free.
     */
    public static List<SectionKey> column(int chunkX, int chunkZ,
                                          int minSectionY, int maxSectionYInclusive) {
        if (maxSectionYInclusive < minSectionY) {
            return List.of();
        }
        List<SectionKey> out = new ArrayList<>(maxSectionYInclusive - minSectionY + 1);
        for (int y = minSectionY; y <= maxSectionYInclusive; y++) {
            out.add(new SectionKey(chunkX, y, chunkZ));
        }
        return out;
    }
}
