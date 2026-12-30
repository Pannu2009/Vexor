/**
 * ChronicX stage 5 (render-integration), sink half.
 *
 * <p>{@link TerrainSink} is the host-facing seam and
 * {@link GlTerrainSink} the GL-backed store of uploaded section
 * meshes. Render thread only. Input is cached section meshes plus
 * {@link FrameParams}; output is uploaded geometry ready to draw, or
 * an honest not-ready/false result meaning "let vanilla draw instead".
 *
 * <p>Boundary: owns uploaded geometry, not section lifecycle. It does
 * not read the world, mesh, decide visibility, or decide suppression;
 * it draws only what the mesh-cache marked current and visibility
 * marked visible. A sink failure degrades to vanilla, never to a hole.
 *
 * <p>No duplicate vanilla work: a section layer is uploaded once per
 * accepted generation and redrawn from the cache, never re-uploaded
 * per frame, and never drawn in the same frame vanilla draws it. See
 * {@code docs/chronicx-separation.md}.
 */
package com.arzh.vexor.chronicx.sink;
