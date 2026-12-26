# GL bridge + draw loop — design note (2026-12-26)

Spec: assigned part "GL bridge + draw loop" closing the GL-drawing gap from
the audit of the original-shaped tree. No Sodium/Majium code, names,
constants, or structure consulted; only `docs/OLD-NAME-LIST.txt` identifiers
for collision checking (all new type names checked, zero collisions).
Vertex format is the existing VEXOR 32-byte layout (`QuadVertexLayout`);
nothing about it changes here.

## The origin bug this part must not reintroduce

`DrawBatch.mergedRanges()` merged adjacent same-kind contiguous entries into
a `DrawRange` that carried no section. Two neighbouring sections whose arena
ranges happened to touch would merge into one range, and whichever section
origin the caller then applied would be wrong for the other section's
vertices — the same class of bug as the audited coordinate collapse, one
level up. Fix: `DrawRange` now carries its `SectionAddress`, and merging
requires same section **and** same kind **and** contiguity. The draw loop
additionally draws per-section entries and sets the
`uSectionOriginMinusCamera` uniform once per section entry, computed by
`SectionTransform.originMinusCamera` (the one origin-application point).
Ranges are a batching hint for callers; the loop does not need them to be
correct, which is deliberate defence in depth.

## Layering

- Pure (`draw/`): `TerrainDrawLoop` (pass ordering, per-section uniform,
  fail-open), `TerrainGlPort` (the interface it drives), `GlFailureGate`
  (fail-open latch, log-once), `BufferLedger` (capacity/upload/orphan
  accounting + growth policy), `QuadIndexPattern` (shared index data),
  `FrameState`/`FrameReport`/`DrawOutcome`/`GlDrawException`.
  All unit-testable with a fake port; no GL, no Minecraft.
- LWJGL (`draw/gl/`): `LwjglTerrainBridge` implements both the existing
  `GlBridge` (buffers/fences/uploads for `UploadRing`) and `TerrainGlPort`
  (frame/pass/section drawing). It is the only file in the tree that imports
  LWJGL. Core stays testable; swapping the GL binding touches one package.

## Buffer model

One terrain vertex buffer (the arena backing store) created at
`initialise(capacityBytes)`; its handle is exposed so `UploadRing` writes
section bytes into it at arena offsets. `makeBuffer` additionally creates
standalone buffers (staging/other) tracked by handle.

Uploads: `writeBuffer` uses `glBufferSubData` for partial writes. When a
write covers the whole buffer, the buffer is first orphaned
(`glBufferData` with null data, same size/usage) so the driver can hand back
fresh storage instead of stalling on in-flight reads of the old contents;
`respecBuffer` orphans explicitly when resizing. Orphaning the whole arena
for a partial section upload would destroy other sections, so partial
writes never orphan — that trade-off is documented in code. Usage hint is
`GL_DYNAMIC_DRAW`: contents change as sections bake/unbake, drawn every
frame meanwhile.

Index buffer: one shared quad pattern (0,1,2 / 0,2,3 per quad, relative
indices) with `glDrawElementsBaseVertex`, so any section draws from the same
EBO by passing its first vertex as base. Capacity grows geometrically
(doubling, policy in `BufferLedger`) and growth re-specifies the EBO
(orphan + refill), never edits in place. Initial capacity 1,024 quads
(24 KiB of indices): covers small render distances without a regrow, small
enough to waste nothing meaningful. Index type is u32 because a section
arena easily exceeds 65,535 vertices.

## Vertex attribute binding (matches QuadVertexLayout + shader locations)

| Loc | Field | Pointer call | Why |
|---|---|---|---|
| 0 | position i16×3 @0 | `glVertexAttribIPointer(GL_SHORT)` | integer attribute: shader reads `ivec3`, divides by 256 itself; a normalised float pointer would destroy fixed-point range |
| 1 | flags u16 @6 | IPointer `GL_UNSIGNED_SHORT` | shader reads `uint` |
| 2 | uv f32×2 @8 | `glVertexAttribPointer(GL_FLOAT)` | plain floats |
| 3 | colour u8×4 @16 | Pointer `GL_UNSIGNED_BYTE`, normalised | shader reads `vec4` 0..1; R is lowest byte in memory, matching attribute byte order on little-endian hosts (layout assumption already documented) |
| 4 | light u16×2 @20 | IPointer `GL_UNSIGNED_SHORT` | shader reads `uvec2` levels 0..15 |
| 5 | normal i8×3 @24 | Pointer `GL_BYTE`, normalised | GL maps −128..127 → −1..1; encoder clamps to ±127, so decoded magnitude is ≤127 (GL signed-normalised, matches encoder) ≈ 0.992 — a documented 0.8% scale difference vs the CPU decoder's /127, invisible for directional shading, noted in GAPS |
| 6 | material u8 @27 | IPointer `GL_UNSIGNED_BYTE` | shader reads `uint` |

Reserved u32 @28 is not bound.

## Shader program

Compiled/linked from the existing `vexor_terrain.vsh/.fsh` sources (passed
in, or loaded from classpath resources by `createDefault`). Compile/link
status is checked; on failure the info log is carried in `GlDrawException`.
Required uniform locations are resolved once at initialise; a missing
uniform is an initialise failure (fail-open), not a silent no-op, because a
renamed uniform would otherwise render garbage quietly.

## Frame/pass state

`beginFrame` saves the caller's program, VAO, 2D texture binding, and
blend/depth enable + depth-mask state, binds VEXOR's, sets frame uniforms
(view-projection, atlas on unit 0, sky/fog), and `endFrame` restores the
saved state. Pass state from first principles: opaque/cutout blend off +
depth write on (cutout sets alpha cutoff), translucent blend on
(src-alpha, 1−src-alpha) + depth write off. Texture ownership stays with
the caller: the atlas texture id arrives in `FrameState`; the bridge binds
but never creates/deletes it.

## Fail-open

`glGetError` is checked at defined points: after initialise steps, after
shader compile/link, after buffer creation/respec, after each pass, and at
frame end — not per section draw, to avoid driver round-trips scaling with
section count. Any error, shader failure, or exception from the port trips
`GlFailureGate`: logged once, loop returns `FELL_BACK`, and every later
frame short-circuits to `FELL_BACK` without touching GL until an explicit
`reset()` (renderer restart / dimension change). The loop never throws into
the game loop. A mid-frame failure still attempts `endFrame` state restore
in a finally block; if restore itself fails, that is swallowed after
tripping the gate — the game is already falling back to vanilla.

## Cleanup

`close()` is idempotent: deletes fences, standalone buffers, EBO, VBO, VAO,
program; safe to call twice, safe after failed initialise. Dimension change
= `close()` + `initialise(...)` again (or a fresh bridge) + gate reset by
the caller. All GL calls assume the render thread with a current context;
documented, not enforced.

## Known gaps (also in GAPS.md)

- Runtime NOT_RUN: no GL context or Minecraft boot in this environment;
  compile-checked against LWJGL 3.3.3 core jar only.
- Shader wiring into Minecraft's shader system, atlas texture creation,
  and who calls the loop per frame are platform/pipeline parts, not this one.
- Normal attribute scale 127 (GL signed-normalised, matches encoder) vs CPU /127 (above).
- Single terrain arena buffer; multi-arena/bucket buffers would need a
  VAO-per-buffer or rebind-per-section policy.
- No instancing/indirect draws; one draw call per section entry.
