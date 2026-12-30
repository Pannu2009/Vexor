/**
 * ChronicX stage 4 (mesh-cache) and host glue.
 *
 * <p>Owns section lifecycle on the main/render thread: generations,
 * dirty/invalidated state, the mesh request queue, frame budgets, and
 * the suppression decision ({@code host.core.SectionRegistry},
 * {@code host.core.SuppressionPolicy}). {@link HostRuntime} drains
 * finished mesh outcomes into the registry and submits snapshots for
 * queued sections; the {@code host.draw} subpackage is the draw seam
 * toward render-integration.
 *
 * <p>Boundary: decides whether a section is current, stale, dirty, or
 * drawable, and whether vanilla draws may be suppressed. It does not
 * own GPU buffers, mesh geometry, read the world except through the
 * pipeline probe, or issue draw calls. Workers never touch the
 * registry.
 *
 * <p>No duplicate vanilla work: vanilla is suppressed only when the
 * gate passes (sink ready, coverage stable, no known conflict), so a
 * section layer is drawn by vanilla or by ChronicX, never both and
 * never neither. Invalidation re-queues only changed sections and
 * shell-affected neighbours; unchanged sections reuse their cached
 * mesh. See {@code docs/chronicx-separation.md}.
 */
package com.arzh.vexor.chronicx.host;
