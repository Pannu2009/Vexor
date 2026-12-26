# GAPS

Runtime status: **NOT_RUN** — nothing booted in Minecraft.
Compile status: 151 source files compile on JDK 21 (pure tree + tests +
draw/gl vs LWJGL 3.3.3, compile-check only); all 22 test harnesses pass.
The 5 Minecraft-dependent files (4 screen GUI +
textbatch/mc/MinecraftTextAdapter) are compile-unverified (no MC jars)
and excluded explicitly in tools/verify.sh.
Missing hard cores: actual mesher, portal-mask producer, Minecraft
model adapter and other MC adapters, entrypoint/mixins/mods.toml/build,
per-surface-kind mesh split. (Inter-module pipeline + settings
persistence closed in Part 8, pure-Java/fake-tested.)

## Missing (spec §8 — platform/build part did not complete)
- NeoForge entrypoint, mixin configs/mixins, mods.toml, build files
  (build.gradle/settings.gradle/gradle.properties).
  Consequence: tree does not yet compile as a standalone mod; pure-Java
  core compiles standalone, GUI layer needs MC jars + mappings check.
- Closed in Part 8: config persistence, core.VexorSettings →
  screen.SettingsAccess adapter, perf overlay gating logic
  (OverlayGate). PerfOverlay box rendering itself remains MC-GUI,
  compile-unverified.

## Partial / integration gaps
- bake: no SectionSnapshot implementation backed by real chunk data;
  no camera-move reprioritisation sweep; outcomes deliver on worker threads.
- sight: portal masks must be computed during baking; no temporal coherence.
- draw/gl-bridge: LWJGL bridge + draw loop implemented and compile-checked
  against LWJGL 3.3.3 (core + opengl jars, /tmp only, not vendored), unit
  tests pass with a fake port; runtime NOT_RUN — no GL context or Minecraft
  boot, so driver behaviour (orphaning, fences, state restore) is
  unverified. Shaders not wired into MC shader system; atlas texture
  creation/ownership is the caller's; who calls the loop per frame is
  pipeline/platform. Single terrain arena buffer (no multi-arena VAO policy);
  one draw call per section entry (no indirect/instanced draws). Light
  curve/fog untuned; per-quad (not per-vertex) light.
- blend: intersecting/large translucent quads can order wrong (documented
  trade-off); geometry changes need caller reset().
- screen: slider click-to-set (no drag), wheel-only scroll, search matches
  option ids not localised labels, CPU% whole-process.
- model: no Minecraft-facing model adapter; no per-vertex AO channel;
  paint packing assumes ≤16 SurfaceKind constants (validated).
- vault: no persistence/compression; eviction scan O(bucket count);
  whole-bucket LRU retention trade-off documented.

## Part 2 — world/noise gaps
- No Minecraft adapter: nothing in worldgen calls com.arzh.vexor.world yet
  (platform/wiring part). Behaviour preserved is the optimisation layer
  (reuse, memoisation, batching, fail-open, gate/counters), not yet
  integrated into chunk generation.
- Identical-output guarantee is bit-identical vs this module's own direct
  evaluation. It does NOT reproduce vanilla Minecraft noise values; using
  it to replace vanilla sampling would change worldgen output and needs a
  separate decision/provenance review.
- Memo is direct-mapped replace-on-collision (no recency policy);
  hit rate under real worldgen query patterns is unmeasured. No speed
  claim made.
- Runtime NOT_RUN in Minecraft.

## Part 6 — memory/startup gaps
- No Minecraft adapters: nothing hooks resource reload, model loading, or
  lifecycle/startup events yet (platform/wiring part).
- CanonicalPool identity guarantee holds only while entry resident;
  content equality is caller's key responsibility.
- DeferredInit cyclic tasks stay PENDING by design (reported, never run).
- StartupPlanner costs are caller estimates; no measured calibration.
- Runtime NOT_RUN in Minecraft; no memory/startup speed claim.

## Part 7 gaps
- logic: no Minecraft adapter; nothing in game calls EntityGrid/
  GoalScheduler/CollisionBroadphase/TickDistanceGate yet.
- Scheduler finite budget changes goal timing by design; opt-in only,
  unmeasured in game; presets must never enable TickDistanceGate
  (Part 8 config keeps throttles in a separate namespace and preset
  application asserts them unchanged; TickDistanceGate itself is not
  yet bound into that config).
- EntityGrid/GoalScheduler single-threaded (server-thread assumption).

## Part 10 — own equivalents gaps
- No Minecraft wiring: entity render hook, raycast SightLineSampler impl,
  particle/toast/weather hooks, spawn-chunk server wiring, screen/
  persistence for ClientExtrasSettings — all platform/pipeline.
- Saturn skipped by instruction (no behaviour implemented).
- Runtime NOT_RUN in Minecraft.

## Part 4 — textbatch gaps
- No call-site wiring: nothing feeds TextBatcher yet (font/HUD/sign hooks
  are platform/pipeline). Atlas texture ownership and buffer endBatch
  stay with the caller.
- MinecraftTextAdapter compile-unverified (no Minecraft jars); APIs used
  listed in its javadoc. Supports stateKey 0 only; nonzero fails open to
  immediate drawing by design. Packed-light layout assumed standard.
- Single-threaded (render-thread) contract; no concurrent submission.
- Batching groups consecutive quads only (order-exactness over grouping);
  interleaved atlases flush often by design.
- Runtime NOT_RUN in Minecraft.

## Part 3 — tick/entity-skip gaps
- No Minecraft adapter: nothing supplies EntityFacts or obeys
  SkipDecision yet (platform/wiring part). Exemption flags, distance and
  hurt tick must be filled from real entities there.
- Run budget is first-come within a tick (adapter iteration order); no
  nearest-first sorting in this part. Adapter may sort by distance.
- Render skipping is distance-only; no occlusion/visibility input yet
  (culling coordinator integration is a later part).
- Throttle is opt-in default OFF and must stay out of presets; config
  wiring must preserve that.
- Runtime NOT_RUN in Minecraft. No FPS/parity claim.

## Part 9 — MIT parts gaps
- No Minecraft adapters for memory/logic/diag Part 9 types; nothing calls
  them yet. InternPool identity scope is pool lifetime; OrbMerger works on
  snapshots, entity write-back is adapter work; RecipeIndex signature
  bucketing is caller's; TaskThrottle registration/wiring absent and it is
  default-off by design; LeakWatch sampling cadence/wiring absent.
- Runtime NOT_RUN in Minecraft for all five.

## Part 5 — culling gaps
- No Minecraft adapter: nothing produces NeighbourCover from block states
  yet; mesher does not consume FaceCullJudge yet.
- Part 3 entity advice contract (EntitySkipAdvice/EntityAdviceSource)
  defined here; tick part (Part 3) is in tree but advice is not yet
  wired between them, so it stays UNKNOWN (fail-open) until wired.
- Cover mask 4x4: shapes finer than quarter-face must under-claim or
  report UNKNOWN; hit rate unmeasured. Runtime NOT_RUN.

## Part 8 — host wiring gaps
- Closed: inter-module pipeline (pure Java, fake-tested), settings
  persistence (own schema, atomic save, corrupt-file fail-open),
  VexorSettings->SettingsAccess adapter, perf overlay wiring logic.
- Still missing: NeoForge entrypoint, mixins, mods.toml, build files —
  not included, not stubbed; any future inclusion is API-unverified
  until compiled against real 1.21.1/NeoForge artifacts.
- Snapshot supplier + portal-mask producer are caller interfaces.
- Payload has no per-surface-kind split; pipeline draws sections as
  OPAQUE single-range entries. Multi-kind mesher output is a mesher gap.
- Overlay box rendering remains screen/PerfOverlay (MC GUI,
  compile-unverified); OverlayGate only decides sampling/visibility.
- Runtime NOT_RUN in Minecraft.

## Part 1 — ScalableLux/FlowSched removal gaps
- Removal proven on a copy only; not yet applied to the shipped Majium
  tree, not compiled/boot-tested there. Credits stay until applied +
  verified (docs/part1/GAPS.md). Lighting itself not rebuilt.
- Owner decision flagged: removing the mods.toml incompatible entry
  would newly allow standalone ScalableLux installs.
