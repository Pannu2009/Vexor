# draw — design note (2026-12-26)

Spec source: `docs/ARCHITECTURE.md` + rebuild request behaviour spec §4.
No Sodium/Majium/old-vexor code or shaders were read. Only
`docs/OLD-NAME-LIST.txt` (identifiers) was consulted for name collisions.

## Behaviour

Turn baked local quads into GPU-ready bytes, own the GPU buffer space they
live in, stage uploads without stalling, order draw work by surface kind,
and apply a section's world origin exactly once.

## Vertex layout — `QuadVertexLayout`, 32-byte stride

Chosen here; every field justified from the data itself:

| Offset | Size | Field | Encoding | Why |
|---|---|---|---|---|
| 0 | 6 | position x,y,z | 3× i16 fixed point, 1/256 block | Local coords only ever span a section plus model overhang. 1/256 steps are exact for 1/16-block model grids and for common 1/32, 1/64, 1/128 subdivisions; range −128..+127.996 blocks is ~8× a section, so oversized models never clamp. 6 bytes instead of 12 for f32×3. |
| 6 | 2 | flags | u16 bitfield | Fills the gap to the next 4-byte boundary so UV stays 4-aligned; bits defined by VEXOR (see code), not copied. |
| 8 | 8 | uv | 2× f32 | Atlas UVs need full float precision at large atlas sizes; half floats visibly swim on big atlases. |
| 16 | 4 | colour | u32, bytes R,G,B,A in memory order | One aligned word; byte order matches `GL_UNSIGNED_BYTE` normalised attribute reads on little-endian hosts, and the shader reads it as a normalised vec4. |
| 20 | 4 | light | u32 = block level u16 low, sky level u16 high, each 0..15 | Minecraft light levels are 0..15 by game rule; storing the level (not a pre-scaled lightmap coordinate) keeps the shader free to apply its own curve. |
| 24 | 3 | normal | 3× i8, scaled by 127 | Normals are unit vectors; i8 gives ~0.45° steps, finer than flat-face lighting can show. |
| 27 | 1 | material | u8 index | VEXOR material table index; 256 materials is far beyond terrain needs. |
| 28 | 4 | reserved | u32, must be zero | Pads stride to 32 (power of two: vertex *i* is at `i << 5`, cache-line friendly at 2 vertices/line) and leaves room for a future field without breaking the format. |

Stride 32, all multi-byte fields little-endian (x86/ARM hosts; documented
assumption, encoder writes bytes explicitly so CPU endianness never leaks).

## Coordinate rule

The encoder accepts `core.LocalQuad` — model-local coordinates, no origin —
and writes them verbatim (fixed-point). `SectionTransform.place(...)` is the
only code in the tree that adds a section origin, and it produces
camera-relative world positions for the shader uniform path. A far-away
section therefore cannot distort local geometry; the test suite proves a
quad at section (100000, 64, −100000) encodes identically to the same quad
at the origin, and that `place` adds the origin exactly once.

## Arena — `ArenaAllocator`

Buddy allocator over a fixed byte capacity (power of two, chosen by caller).
Minimum block 256 bytes = 8 vertices = 2 quads: smaller blocks would spend
more bytes on bookkeeping than payload for terrain, whose smallest useful
allocation is a quad strip. Buddy splitting/coalescing gives O(log n)
alloc/free, bounded fragmentation, and trivially verifiable invariants —
chosen over a free-list-with-splitting because coalescing bugs there are the
classic source of slow GPU-memory leaks. Render-thread only; not synchronised,
documented as such. Allocation failure returns an empty handle (fail-open:
caller falls back to vanilla for that section) rather than throwing.

## Upload staging — `UploadRing`

A ring of N staging slots (caller-chosen, default documented in code), each
with a byte buffer and a state machine FREE → FILLING → READY → IN_FLIGHT →
FREE. A slot returns to FREE only when the GL fence token issued for it
reports complete through `GlBridge`. This bounds in-flight staging memory
and never overwrites bytes the GPU may still be reading. If every slot is
busy, `acquire` returns empty and the caller defers the upload a frame
(fail-open, no stall).

## GL boundary — `GlBridge`

All OpenGL calls sit behind a small interface with VEXOR names
(`makeBuffer`, `writeBuffer`, `fenceDone`, …). Pure layout/arena/ring/batch
logic therefore unit-tests with a fake bridge, no GL context, no Minecraft.
A real LWJGL-backed implementation is an integration task (see GAPS):
writing one blind, without a boot test, would be a stub pretending to work.

## Pass ordering — `DrawBatch`

Entries carry a `core.SurfaceKind`. Ordering rule, from rendering first
principles: opaque first (depth writes on, order irrelevant), cutout second
(alpha-test, still depth-writing), translucent last (blending needs everything
opaque already in the depth buffer). Stable within a kind so bake order —
and therefore index-buffer locality — is preserved. Adjacent entries with the
same kind and contiguous arena ranges merge into one draw range.

## Shaders

Original GLSL 330 (`vexor_terrain.vsh/.fsh`) decoding exactly the layout
above: i16 position ÷ 256, plus `uSectionOriginMinusCamera` uniform
(camera-relative, so float precision holds at world-border coordinates),
normal ÷ 127, light levels ÷ 15 with a simple curve, material-driven alpha
cutoff. Not yet wired into Minecraft's shader system — integration gap.

## Why this differs from a typical Sodium-style design

Different stride (32 vs the audited 20), different position encoding
(1/256 fixed point, no origin baked in), buddy arena instead of region
buffers, fence-token upload ring, depth-key transparency handled in `blend`
(not here), own type/method names throughout, GL behind an interface.

## Known gaps

- No LWJGL `GlBridge` implementation yet; no Minecraft shader wiring.
- Index buffer strategy (shared quad index pattern) is described in
  `DrawBatch` but the GL index upload lives with the bridge implementation.
- Light curve and fog in the fragment shader are placeholders for tuning,
  marked in-shader; behaviour is defined, look is not final.
- `core.LocalQuad` carries positions + surface only, so per-vertex paint
  (uv, colour, light, normal, material, flags) travels in draw's own
  `QuadPaint` value type, paired with the quad at encode time.
