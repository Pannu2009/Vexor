package com.arzh.vexor.culling;

import java.util.Objects;

/**
 * The whole face rule, deliberately small:
 * <ul>
 *   <li>opaque neighbour covering all 16 cells hides the face;</li>
 *   <li>identical translucent material (same non-zero id) covering all
 *       cells hides the shared internal face;</li>
 *   <li>everything else draws — including UNKNOWN, partial coverage,
 *       empty neighbours, and gate-off.</li>
 * </ul>
 * No shape tables and no per-block special cases live here; producers
 * express shapes through {@link FaceCoverMask}.
 */
public final class FaceCullJudge {

    private final CullGate gate;
    private final CullCounters counters;

    public FaceCullJudge(CullGate gate, CullCounters counters) {
        this.gate = Objects.requireNonNull(gate, "gate");
        this.counters = Objects.requireNonNull(counters, "counters");
    }

    /**
     * @param selfKind     material behaviour of the block owning the face
     * @param selfMaterial identity of the owning block, 0 = none claimed
     * @param neighbour    cover presented by the adjacent block
     */
    public CullVerdict judge(CoverKind selfKind, int selfMaterial, NeighbourCover neighbour) {
        Objects.requireNonNull(selfKind, "selfKind");
        Objects.requireNonNull(neighbour, "neighbour");
        if (!gate.enabled()) {
            counters.faceDrawnGateOff();
            return CullVerdict.DRAW;
        }
        boolean hidden = neighbour.mask().coversFully() && switch (neighbour.kind()) {
            case OPAQUE -> true;
            case TRANSLUCENT -> selfKind == CoverKind.TRANSLUCENT
                    && selfMaterial != 0
                    && selfMaterial == neighbour.materialId();
            case EMPTY, UNKNOWN -> false;
        };
        if (hidden) {
            counters.faceCulled();
            return CullVerdict.CULL;
        }
        counters.faceDrawn();
        if (neighbour.kind() == CoverKind.UNKNOWN) {
            counters.faceDrawnUnknown();
        }
        return CullVerdict.DRAW;
    }
}
