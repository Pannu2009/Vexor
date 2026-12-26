# Part 4 — text/HUD/sign batching (behaviour spec + design)

Date: 2026-12-26. Written before code. Spec source: Part 4 assignment
behaviour only (text/HUD/sign rendering batching). No upstream code, names,
constants, config keys, mixin targets, or strings consulted. Names checked
against `docs/OLD-NAME-LIST.txt` only.

## Behaviour to preserve

Immediate-mode text drawing issues many tiny draws: one per glyph run, HUD
element, or sign line. Batching accumulates glyph quads that share a texture
atlas and render state, then submits them as one run. Observable behaviour
must not change:

- **Painter order is exact.** Quads reach the sink in submission order.
  Batching may group only *consecutive* quads; it never reorders across an
  atlas/state change. (A per-atlas map would be faster to group but would
  reorder overlapping translucent text — rejected for correctness.)
- **Flush triggers:** atlas change, render-state change, capacity reached,
  explicit flush, frame end. Frame end is explicit flush with its own reason
  so diagnostics can tell them apart.
- **Fail-open:** any error in the batched path disables batching (gate
  trips, counted) and remaining/future quads go through immediate drawing.
  If immediate drawing also fails, the quad is dropped and counted rather
  than crashing the frame. Explicit reset re-arms the gate.
- **Gate:** batching can be switched off; when off, every quad is immediate.
- **Diagnostics:** counters for submitted, batched, flushed runs, flushes by
  reason, immediate fallbacks, drops, gate trips.

## Design (own architecture)

Package `com.arzh.vexor.client.render.textbatch` (client-only feature).

- `GlyphQuad` — immutable value: atlas id, opaque render-state key, four
  corners as (x,y) pairs in submission winding, UV rect, ARGB colour, light
  level. Coordinates are caller space (screen or sign-local); the batcher
  never transforms them, so no coordinate-origin bug class exists here.
- `GlyphSink` — the only output doorway: `drawRun(atlas, state, quads)`
  for a batched run, `drawOne(quad)` for immediate. Pure interface; the
  Minecraft adapter implements it, tests fake it.
- `TextBatcher` — single active run (list + current atlas/state). Append
  is O(1); a key change flushes the run first. Not thread-safe by design:
  text rendering is render-thread work; documented, not synchronised.
- `BatchGate` / `BatchCounters` — enable switch + fail-open latch with
  log-once trip, and plain long counters with a snapshot record.
- `FlushReason` — CAPACITY, ATLAS_CHANGE, STATE_CHANGE, EXPLICIT,
  FRAME_END.

Why this differs from a typical upstream-style design: single consecutive
run instead of per-texture buckets (order-exactness over grouping), opaque
integer state key instead of mirroring any render-type hierarchy, capacity
derived below instead of copied, fail-open latch shared in shape with the
GL gate but independent.

## Constants, derived

- Run capacity 2048 quads. One glyph quad staged as 4 vertices ×
  (3 position + 2 UV + 1 packed colour + 1 light) floats ≈ 112 bytes;
  2048 × 112 ≈ 224 KiB staging — one modest buffer, and a full HUD/sign
  frame of text is typically far below 2048 glyphs, so capacity flushes
  are rare while memory stays bounded.
- Light level validated 0..15 (Minecraft light range, standard term).
- No other magic numbers.

## Minecraft adapter

`textbatch/mc/MinecraftTextAdapter` implements `GlyphSink` over
`VertexConsumer` obtained from a caller-supplied buffer source, converting
quads to four vertices each. It is **compile-unverified** (no Minecraft
jars here); every Minecraft API used is listed in its javadoc and in
GAPS.md. Wiring (who feeds glyphs in, font/atlas ownership, sign/HUD call
sites) is platform/pipeline work, not this part.

## Gaps

- No call-site wiring; nothing feeds the batcher yet.
- Adapter compile-unverified; runtime NOT_RUN.
- No index-buffer/GL submission of its own — sink owns drawing.
- Single-threaded contract; no concurrent submission.
