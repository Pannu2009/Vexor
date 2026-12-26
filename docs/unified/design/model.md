# Design note — model (model compatibility API)

Date: 2026-12-26. Spec source: behaviour spec item 7 in the rebuild request
("model compatibility layer with your own API names") plus ARCHITECTURE.md.
No Sodium/Majium/FRAPI code, names, or layout consulted. Only
`docs/OLD-NAME-LIST.txt` was checked for name collisions.

## Behaviour

Other code (built-in model handling now, third-party models later) needs a
small, stable way to hand VEXOR four-corner faces with surface properties,
without knowing anything about baking, buffers, or draw passes. This module
is that doorway:

- `ModelBridge` — a registry mapping namespaced ids (`namespace:path`) to
  emitters. Registration is explicit, duplicates are rejected, lookup of an
  unknown id fails loudly instead of silently rendering nothing.
- `QuadSink` — the receiving end. Emitters push finished quads; they never
  see storage. A collecting sink is provided for tests and simple callers.
- `QuadDraft` — one immutable block-local quad: 4 corners, each with
  position, UV, colour, light, and a face normal, plus its `SurfacePaint`.
- `QuadView` — read-only access to a quad's data, so consumers (bake, blend)
  depend on the view, not on how the quad was produced.
- `SurfacePaint` — how a surface should be treated: which core
  `SurfaceKind` it belongs to, shading style, emissive flag, tint slot, and
  alpha cutoff. Packed into one `long` with a bit layout invented here.
- `QuadTransforms` — UV rotate/flip helpers operating on drafts, returning
  new drafts (drafts are immutable).

## Why this shape differs from a typical Sodium/FRAPI-style design

- Push-based sink of immutable value objects, rather than a mutable quad
  view that emitters fill in place and the renderer reads back. Immutability
  costs an allocation per quad at model-build time (not per frame), and in
  exchange quads can be cached, shared across sections, and handed to worker
  threads without copying or synchronisation.
- No builder object with dozens of setter methods mirroring a vertex
  format. A draft is built from plain arrays through one builder that
  validates finiteness and ranges up front, so bad model data fails at
  emission time, not inside a worker thread.
- Paint is a single packed value with our own field widths (see
  `SurfacePaint`), not an interned object graph with finder/lookup layers.
- Names are invented for this API (`QuadDraft`, `SurfacePaint`, `QuadSink`,
  `ModelBridge`, `ShadeStyle`). None appear in the old-tree name list;
  `QuadView` is a plain English description of the type and also absent
  from that list.

## Coordinate rule

Draft positions are block-local (a unit cube spans 0..1 on each axis;
oversized models may exceed it, accepted range −1..2 per axis, justified in
code). Drafts carry no section or world origin. Bake translates block-local
to section-local by adding the block's offset inside its section; the
section world origin is applied once at draw time per ARCHITECTURE.md.
Nothing in this module ever adds a world origin.

## Integration with core/bake

`SurfacePaint` holds a core `SurfaceKind` directly. Conversion from
`QuadDraft` to core `LocalQuad` goes through `LocalQuadFactory`;
`SectionLocalQuadFactory` is the default implementation (block-local +
block offset = section-local positions, kind from paint). `BakeQuadSink`
adapts a `QuadSink` stream into converted `LocalQuad`s for the bake
pipeline. UV/colour/light/normal/paint stay on the draft, which bake
keeps alongside the `LocalQuad`.

## Known gaps

- No Minecraft-facing adapter yet (reading vanilla baked models into drafts
  is platform/bake work; when written, its Minecraft APIs will be listed in
  the provenance log). This module is pure Java.
- Paint packing assumes `SurfaceKind` has at most 16 constants (4-bit
  field, validated at pack time); if core grows past that, widen the field.
- No per-vertex ambient-occlusion channel; shading style is per-surface.
  Revisit if bake needs AO baked into drafts.
