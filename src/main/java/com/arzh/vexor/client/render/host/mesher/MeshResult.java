package com.arzh.vexor.client.render.host.mesher;

import java.util.List;
import java.util.Objects;

/**
 * Outcome of meshing one section: the quads, a per-surface-kind count so
 * the caller can size/split draw batches without re-walking the list, and
 * a cancellation flag.
 *
 * <p>{@code cancelled} means the snapshot reported cancellation while
 * meshing. The quad list is then a PARTIAL mesh: every quad in it is
 * individually valid, but the section is incomplete. Callers should
 * discard a cancelled result and re-mesh later; the partial list is
 * returned (rather than thrown away inside the mesher) only so callers
 * and tests can inspect how far meshing got.
 *
 * <p>The counts always describe the list actually returned, partial or
 * not, and always sum to {@code quads.size()} — the constructor enforces
 * that invariant so a hand-built result cannot lie about its contents.
 *
 * <p>The list is copied into an unmodifiable list; the quads themselves
 * are immutable values.
 */
public record MeshResult(
        List<PaintedQuad> quads,
        int opaqueCount,
        int cutoutCount,
        int translucentCount,
        boolean cancelled) {

    public MeshResult {
        Objects.requireNonNull(quads, "quads");
        if (opaqueCount < 0 || cutoutCount < 0 || translucentCount < 0) {
            throw new IllegalArgumentException("counts must not be negative: opaque="
                    + opaqueCount + " cutout=" + cutoutCount
                    + " translucent=" + translucentCount);
        }
        // List.copyOf also rejects null elements.
        quads = List.copyOf(quads);
        int sum = opaqueCount + cutoutCount + translucentCount;
        if (sum != quads.size()) {
            throw new IllegalArgumentException(
                    "counts sum to " + sum + " but quads holds " + quads.size());
        }
    }

    /** Total quad count; equals {@code quads().size()}. */
    public int quadCount() {
        return quads.size();
    }

    /** Empty, non-cancelled result (an all-air section meshes to this). */
    public static MeshResult empty() {
        return new MeshResult(List.of(), 0, 0, 0, false);
    }
}
