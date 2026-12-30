/**
 * ChronicX stage 3 (mesh-gen).
 *
 * <p>Turns an immutable section snapshot into quads per render layer
 * ({@link SectionMesher}, {@link SectionModelMesher},
 * {@link FluidMesher}). Runs on worker threads under the pipeline
 * scheduler; implementations are stateless with respect to the world.
 *
 * <p>Boundary: input is the snapshot only, including its neighbour
 * shell, light, and tint samples. No live-world reads, no registry or
 * mesh-cache access, no visibility decisions, and no GL. Face culling
 * inside the section belongs here; section-level visibility culling
 * belongs to stage 2. Results carry the snapshot generation so stage 4
 * can discard stale output.
 *
 * <p>No duplicate vanilla work: mesh only sections the mesh-cache
 * marked dirty, reuse sampled light/tint/model data instead of
 * recomputing what vanilla produced, and never mesh a generation that
 * has already been superseded. See {@code docs/chronicx-separation.md}.
 */
package com.arzh.vexor.chronicx.meshing;
