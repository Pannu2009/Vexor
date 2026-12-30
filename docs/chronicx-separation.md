# ChronicX separation (Phase 1)

This document defines the stage boundaries inside ChronicX. It is a
documentation-only separation: no behaviour, threading, or call order is
changed by it. Each stage has one job, one input shape, and one output
shape. A stage must not reach back into an earlier stage's data source,
and must not redo work an earlier stage (or vanilla) already did.

## Stages

| # | Stage | Package(s) | Input | Output | Thread |
|---|-------|------------|-------|--------|--------|
| 1 | World-data | `com.arzh.vexor.chronicx.pipeline` (`WorldProbe`, `SectionSnapshotExtractor`, `SectionSnapshot`) | Live world, via the host binding only | Immutable `SectionSnapshot` (section + 1-cell neighbour shell) | Main/render thread only |
| 2 | Visibility | `com.arzh.vexor.chronicx.visibility` (`SectionGraph`, `SectionConnectivity`, `Frustum`) | Section connectivity + camera/frustum | Ordered set of visible sections | Main/render thread |
| 3 | Mesh-gen | `com.arzh.vexor.chronicx.meshing`, scheduled by `pipeline.MeshPipeline` | `SectionSnapshot` only | `LayeredMeshResult` / `MeshResult` quads per render layer | Worker threads |
| 4 | Mesh-cache | `com.arzh.vexor.chronicx.host` (`host.core.SectionRegistry`, generations, invalidation, `SuppressionPolicy`) | Mesh outcomes, invalidation events | Section lifecycle state: what is current, stale, dirty, or drawable | Main/render thread only |
| 5 | Render-integration | `com.arzh.vexor.chronicx.sink` + `com.arzh.vexor.chronicx.gl` (`TerrainSink`, `GlTerrainSink`, `DrawSubmitter`) | Cached section meshes + visible set + `FrameParams` | GL uploads (once per generation) and draw calls, or "not ready" | Render thread only |

Data flows in one direction: world-data -> mesh-gen -> mesh-cache ->
render-integration, with visibility deciding which cached sections
render-integration draws. The only feedback edge is invalidation
(world changed -> mesh-cache marks sections dirty -> world-data
re-snapshots those sections), and it carries section coordinates and
generations only, never meshes or world references.

## Boundary rules per stage

### 1. World-data (`pipeline`)
- The only stage that touches the live world, and only through
  `WorldProbe`, implemented by the host binding. Pure ChronicX code
  never sees game types.
- Reads each needed cell once, on the main thread, into an immutable
  snapshot including the neighbour shell, light, and tint samples.
- Must not mesh, cull, upload, or decide suppression.

### 2. Visibility (`visibility`)
- Pure geometry/graph work over connectivity and frustum data. No world
  reads, no meshing, no GL.
- Produces the visible-section set once per frame; later stages consume
  that result instead of re-culling.

### 3. Mesh-gen (`meshing`, scheduled by `pipeline.MeshPipeline`)
- Workers mesh snapshots only. They never touch the world, the
  registry, or GL.
- Face culling inside a section (against the snapshot shell) belongs
  here; section-level visibility culling does not.
- Results are tagged with the snapshot generation so the mesh-cache
  can discard stale output instead of applying it.

### 4. Mesh-cache (`host`)
- Owns section lifecycle: generations, dirty/invalidated state, the
  request queue, frame budgets, and the suppression decision.
- Decides *whether* a section may be drawn or must be re-meshed; it
  does not own GPU buffers and does not draw.
- Main/render thread only; workers never touch the registry.

### 5. Render-integration (`sink`, `gl`)
- Owns uploaded geometry and GL state. Uploads a section layer once
  per accepted generation and reuses it across frames.
- Draws only sections the mesh-cache says are current and visibility
  says are visible; it does not re-mesh, re-cull, or re-read the world.
- Reports readiness honestly: `ready()` / a `false` draw result means
  "let vanilla draw instead". A sink failure degrades to vanilla,
  never to a hole in the world.

## No duplicate vanilla work

These rules keep ChronicX from paying for the same work twice, once in
vanilla and once in ChronicX:

1. **One drawer per section layer per frame.** Vanilla terrain draws
   are cancelled only when the suppression gate passes (sink ready,
   coverage stable, no known renderer conflict). If the gate fails,
   vanilla draws and ChronicX must not also draw that layer. Never
   both, never neither.
2. **No meshing what vanilla will draw anyway.** While vanilla is
   drawing (idle or observe/parity mode), ChronicX meshing stays
   budgeted and observational; it must not silently become a second
   full meshing pipeline competing with vanilla's.
3. **Reuse vanilla-computed data.** Light, biome tint, and baked-model
   data are sampled once into the snapshot; no stage recomputes light
   propagation, re-derives tints, or re-bakes models that the game
   already produced.
4. **Mesh only what changed.** Invalidation marks the changed section
   (and neighbours whose shell it affects) dirty. Unchanged sections
   reuse their cached mesh; queued duplicate requests coalesce, and
   superseded generations are discarded, not meshed twice.
5. **Cull once.** The visibility result is computed once per frame and
   shared by every layer draw; render-integration does not re-run
   frustum/occlusion culling per layer, and mesh-gen does not do
   section-level culling at all.
6. **Upload once.** A cached mesh is uploaded once per generation and
   redrawn from the arena; per-frame re-upload of unchanged geometry
   is forbidden. Removal/release frees the slot exactly once.
7. **Bounded main-thread work.** Snapshot extraction, outcome
   draining, and uploads run under frame budgets, so separation work
   never stalls the thread vanilla also needs.

## Changing a boundary

Moving work between stages, adding a feedback edge, or letting a stage
read an earlier stage's source is a design change: update this document
and the affected `package-info.java` files in the same change, and say
which no-duplicate-vanilla rule the change affects.
