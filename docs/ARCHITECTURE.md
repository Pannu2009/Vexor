# VEXOR renderer — original architecture (2026-12-26)

Written from the behaviour spec in the rebuild request. No Sodium/Majium code,
names, layout, constants, or strings consulted. The only old-tree artefact used
is `docs/OLD-NAME-LIST.txt` (type identifiers only) for collision checking.

## Module boundaries (own names, own shape)

Root: `com.arzh.vexor.client.render`

| Module | Responsibility | Key types (invented here) |
|---|---|---|
| `core` | settings, section addressing, local-quad value type, coordinate rule | `VexorSettings`, `SectionAddress`, `LocalQuad`, `SurfaceKind` |
| `sight` | frustum test + occlusion walk | `FrustumPlanes`, `PortalMask`, `SightWalker`, `SightBudget` |
| `vault` | section storage, bucket geometry, memory ledger | `SectionVault`, `VaultBucket`, `SlotHandle`, `MemoryLedger` |
| `bake` | worker meshing: bounded queue, cancellation, neighbour signals, fail-open | `BakeQueue`, `BakeCrew`, `BakeTicket`, `NeighborSignal`, `BakeOutcome` |
| `draw` | vertex layout, buffer arena, upload ring, pass ordering | `QuadVertexLayout`, `ArenaAllocator`, `UploadRing`, `DrawBatch`, `SectionTransform` |
| `blend` | transparency ordering | `DepthKeySorter`, `QuadDepthKey` |
| `screen` | video settings UI + perf overlay | `SettingsScreen`, `CategoryRail`, `OptionRow`, `PresetDeck`, `PerfOverlay`, `PerfSampler` |
| `model` | model compatibility API (own names) | `ModelBridge`, `QuadSink`, `QuadView`, `SurfacePaint` |
| `platform` | NeoForge entrypoint, mixins, config persistence | `VexorClient`, `SettingsStore` |

## Coordinate rule (fixes the audited bug)

Model-local vertex coordinates stay model-local everywhere in bake/vault/blend.
A section's world origin is applied exactly once, in
`draw.SectionTransform.place(...)`, at draw/upload time. `LocalQuad` validates
local range and carries no origin. A unit test proves a quad belonging to a far
section keeps identical local coordinates.

## Vertex layout (chosen here, documented in draw design note)

32-byte stride. Position: 3× signed 16-bit fixed point, 1/256-block steps
(local range −128..+127.996 blocks, far beyond a 16-block section, exact for
1/16-block model grids). Then flags u16, UV 2×f32, colour u32, light u32,
normal 3×i8 + material u8, reserved u32. Not the audited 20-byte format.

## Bucket geometry (chosen here)

Vault buckets are 4×4×4 sections = 64 slots. Rationale: one bucket upload is
bounded and cache-friendly; eviction granularity is small; address math is
shifts. Memory estimates are computed from actual slot byte counts in
`MemoryLedger`, not copied constants.

## Transparency algorithm (chosen here)

Per-quad depth keys + stable radix sort far-to-near, with a bounded
re-sort trigger when the camera crosses a section boundary or turns past a
threshold derived from angular error. Trade-off vs BSP: intersecting
translucent quads can blend in the wrong order; in exchange the sort is
O(n), allocation-light, and cannot explode on pathological geometry.

## Fail-open rule

Any bake/draw error marks the section for vanilla rendering and logs once.
VEXOR never takes the game down with it.
