/**
 * ChronicX stage 1 (world-data) and the mesh-gen scheduler.
 *
 * <p>World-data boundary: this is the only stage that touches the live
 * world, and only through {@link WorldProbe}, implemented by the host
 * binding on the main/render thread. {@link SectionSnapshotExtractor}
 * copies a section plus its 1-cell neighbour shell, with light and tint
 * samples, into an immutable {@link SectionSnapshot}. Workers never
 * touch the probe, and pure pipeline code never sees game types.
 *
 * <p>{@link MeshPipeline} only schedules stage 3 (mesh-gen): it queues
 * snapshots for worker meshing, coalesces duplicate requests, and
 * discards superseded generations. It does not read the world itself,
 * decide visibility, own the mesh cache, or draw.
 *
 * <p>No duplicate vanilla work: cells, light, and tints are sampled
 * once into the snapshot; no later stage re-reads the world or
 * recomputes data vanilla already produced. See
 * {@code docs/chronicx-separation.md}.
 */
package com.arzh.vexor.chronicx.pipeline;
