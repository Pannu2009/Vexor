# Part 8 — host wiring (renderer/settings)

Date: 2026-12-26. Spec source: Part 8 assignment + existing VEXOR modules.
No upstream code/names/constants/config structure consulted. This part wires
existing VEXOR modules together; it does not restart the renderer and does
not implement the mesher, portal-mask producer, Minecraft adapter,
entrypoint, mixins, mods.toml, or build files (still missing, see GAPS.md).

## Behaviour

Per frame, on the render thread:
1. If the master renderer switch is off, report fallback and do nothing
   else (fail-open to vanilla).
2. Sight-walk from the camera section (frustum + portal masks supplied by
   caller; portal producer is another part).
3. For each visible section: if a baked mesh is resident, add a per-section
   draw entry; otherwise submit a bake request (coalesced by BakeQueue) and
   count it as pending — never block the frame waiting for meshing.
4. Drain completed bake outcomes from a thread-safe inbox (workers deliver
   there; only the render thread touches vault/arena/GL): store payload in
   the vault, allocate arena space, upload bytes through GlBridge.
   VanillaFallback outcomes mark the section vanilla-drawn; Cancelled is
   dropped. Either way the frame continues.
5. Draw the batch through TerrainDrawLoop (per-section origin uniform,
   fail-open gate already inside).
6. Perf overlay: sample a frame only when the overlay toggle is on; expose
   the reading only then.

Dimension change / shutdown: cancel outstanding tickets, clear inbox,
vault, arena allocations; the GL bridge close is the caller's (platform).

## Why this shape differs from upstream-style design

- One config document, own text format (`key=value`, version header,
  unknown keys preserved), not a copied config tree/keys. Catalog option
  ids are VEXOR's own (screen part). Gameplay throttles live in a separate
  `throttle.*` namespace, opt-in, default off, and presets structurally
  cannot touch them: PresetDeck only writes catalog ids, and the preset
  applier here additionally asserts throttle values are unchanged.
- Pipeline is a plain orchestrator over interfaces (mesher, snapshot
  supplier, portal lookup, GL port/bridge) so the whole frame runs in unit
  tests with fakes — no Minecraft, no GL context.
- Arena allocation is one range per section (payload carries no per-kind
  split yet; entries are OPAQUE). Multi-kind payload splitting is a mesher
  gap, logged, not faked here.

## Constants

- Vault byte budget default: 256 MiB — derived as ~4x the arena capacity
  below so CPU-side payloads can be re-uploaded after arena eviction
  without re-baking; both are settings-clamped, not magic behaviour.
- Arena capacity default: 64 MiB. At 32 B/vertex, 128 B/quad that is
  ~524k quads resident — order of a 12-section-radius surface set; larger
  radii re-bake/evict rather than grow unboundedly.
- Config clamp ranges come from OptionCatalog (already derived there) and
  VexorSettings.sanitise().

## Fail-open points

Renderer disabled, sight exception, bake failure, arena exhaustion
(section skipped + counted, vanilla covers it), GL gate trip, config parse
error (defaults + counter, file left untouched), config write error
(reported, in-memory settings keep working). Nothing throws into the
game loop from pipeline frame or config load.

## Gaps

Entrypoint/mixins/mods.toml/build still missing (platform part); snapshot
supplier and portal masks are caller-supplied interfaces; per-kind mesh
split missing; overlay rendering itself is screen/PerfOverlay (MC GUI,
compile-unverified); runtime NOT_RUN.
