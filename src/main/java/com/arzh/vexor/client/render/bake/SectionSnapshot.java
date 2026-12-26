package com.arzh.vexor.client.render.bake;

/**
 * Minimal immutable read view of one section (plus whatever border data the
 * platform chooses to include), handed to a {@link SectionMesher} on a worker
 * thread. Block states are exposed as opaque integer ids so bake stays free
 * of Minecraft types; the platform snapshot decides what ids mean.
 *
 * <p>Coordinates are section-local block coordinates. Model-local vertex
 * coordinates produced from a snapshot stay model-local; a section origin is
 * applied once at draw time, never here.
 */
public interface SectionSnapshot {

    SectionRef section();

    /** Opaque block-state id at section-local coordinates (each 0..15). */
    int blockStateId(int localX, int localY, int localZ);

    /** True once the owning ticket has been cancelled; long meshers should poll. */
    boolean cancellationRequested();
}
