package com.arzh.vexor.culling;

import java.util.Objects;

/**
 * What the block on the other side of a face presents to that face.
 * {@code materialId} identifies identical-material neighbours (for the
 * translucent internal-face rule); 0 means "no identity claimed" and never
 * matches. Producers that cannot determine coverage must use
 * {@link #unknown()} so the judge fails open.
 */
public record NeighbourCover(CoverKind kind, FaceCoverMask mask, int materialId) {

    public NeighbourCover {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(mask, "mask");
        if (kind == CoverKind.EMPTY && mask.bits() != 0) {
            throw new IllegalArgumentException("empty neighbour cannot cover cells");
        }
    }

    public static NeighbourCover unknown() {
        return new NeighbourCover(CoverKind.UNKNOWN, FaceCoverMask.NONE, 0);
    }

    public static NeighbourCover empty() {
        return new NeighbourCover(CoverKind.EMPTY, FaceCoverMask.NONE, 0);
    }

    public static NeighbourCover opaqueFull(int materialId) {
        return new NeighbourCover(CoverKind.OPAQUE, FaceCoverMask.FULL, materialId);
    }
}
