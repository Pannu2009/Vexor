> SUPERSEDED by docs/RENDERER-RC6.md (0.5.1-rc6). rc5 drain discarded its list (observation only) and its frame hook ran on the client tick; both fixed in rc6.

# VEXOR renderer rc5 (runtime NOT_RUN)
Own implementation, no Majium/Sodium code copied. Stage: VEXOR-owned chunk-section
dirty tracking (setSectionDirty/setBlockDirty/allChanged hooks), neighbour propagation,
coalescing, bounded store (8192), nearest+anti-starvation rebuild scheduling,
adaptive frame budget, frustum AABB logic, face-culling rule, batch planning,
diagnostics via /vexor renderer, config renderer_* (default scheduler ON).
Vanilla still meshes/draws terrain: scheduler never cancels vanilla rebuilds,
so failure mode is wasted bookkeeping, not invisible chunks. Full mesh/buffer
replacement is NOT in this build and parity is not claimed for it.
Eligible sections integrated earlier: 12 worldgen, 17 adaptive-mods, 22 batching, 23 immersive.
Ajay runtime test: boot, world, /vexor renderer, place/break blocks, dimension change, save/reload.
