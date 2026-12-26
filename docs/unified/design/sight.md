# Design note — core + sight (visibility)

Date: 2026-12-26. Spec source: rebuild request behaviour spec + ARCHITECTURE.md.
No Sodium/Majium code consulted; only OLD-NAME-LIST.txt for name collisions.

## Behaviour

- `core` holds renderer-wide value types with no Minecraft dependency:
  section addressing, the model-local quad value, surface classification,
  and user settings (including the perf-overlay toggle and the three presets
  named in the spec: Fastest / Balanced / Best Video).
- `sight` decides which 16×16×16 sections are worth drawing from a camera:
  a frustum test per section box, plus a breadth-first walk through section
  "portals" (face-to-face openings) so sections hidden behind solid geometry
  are never visited. The walk is bounded by an explicit budget so a frame
  can cap its cost; sections not reached within budget are simply not drawn
  this frame (fail-open: the caller may fall back to vanilla for them).

## Data structures (chosen here)

- `SectionAddress`: immutable record of section coordinates (sx, sy, sz).
  Block origin derived as `coord << 4` because a section is 16 blocks
  (Minecraft world structure). Packed into a single `long` key with biased
  fields (21 bits x, 21 bits z, 12 bits y after bias) so hash sets of
  addresses are cheap; ranges cover Minecraft's ±30,000,000-block border
  (±1,875,000 sections < 2^21) and y −2048..2047 sections (far beyond the
  −64..320 block build range). Neighbour lookup is coordinate arithmetic,
  not pointer chasing.
- `LocalQuad`: four vertices, each three floats, **model-local only**.
  Validated to a generous local window (−32..+48 blocks: a section is 16,
  models may overhang by up to two sections in either direction before we
  call it a bug). It carries no origin and no section reference — the
  coordinate rule is enforced by the type, not by convention. The single
  place an origin is applied is `draw.SectionTransform` (draw module).
- `PortalMask`: one `int`. Bit layout invented here: for entry face `e`
  (0..5) and exit face `x` (0..5), bit `e*6 + x` set means sight can pass
  from face e to face x through this section. 36 bits needed > 32, so the
  mask is stored as a `long` (bits 0..35). A section with no data defaults
  to `OPEN` (all passable) — fail-open, never cull what we don't know.
  Face numbering invented here: 0=−X, 1=+X, 2=−Y, 3=+Y, 4=−Z, 5=+Z, chosen
  so opposite face = `face ^ 1` and axis = `face >> 1`.
- `FrustumPlanes`: six planes (a,b,c,d) extracted from a view-projection
  matrix by the standard Gribb–Hartmann method (published 1976/2001,
  textbook). AABB test uses the positive-vertex trick: for each plane pick
  the box corner farthest along the normal; if even that is behind, cull.
- `SightWalker`: iterative BFS with an explicit ring-buffer queue of
  (address, entryFace) pairs and a `HashSet<Long>` of visited packed keys.
  No recursion (stack depth must not depend on render distance), no
  per-section object allocation in the hot loop beyond the result list.
- `SightBudget`: max sections visited + max queue pushes; when exhausted
  the walk stops cleanly and reports `truncated=true`.

## Why this differs from a typical Sodium-style design

- Module/type names and boundaries are new (`sight`, `PortalMask`,
  `SightWalker`); nothing mirrors the old tree.
- Connectivity is a single 36-bit face-pair mask in a `long`, computed by
  whoever bakes the section; the walker itself knows nothing about blocks,
  occlusion shapes, or voxel traversal. A Sodium-style design typically
  couples the culler to per-section visibility data structures and graph
  node objects; here the walk state is two primitive arrays + a key set.
- The budget is a first-class input with a truncation report, not an
  internal heuristic.
- Fail-open defaults everywhere: unknown section ⇒ fully passable portal,
  budget exhaustion ⇒ report, don't guess.

## Known gaps

- TODO: portal masks must be computed during baking (bake module); sight
  only consumes them via a lookup interface.
- TODO: no temporal coherence (reusing last frame's walk); every call is a
  fresh BFS. Acceptable for v1, noted for perf work.
- TODO: frustum is tested against the section box only; no near-plane
  section splitting for camera-inside-geometry cases.
- Settings persistence lives in `platform.SettingsStore`, not here.
