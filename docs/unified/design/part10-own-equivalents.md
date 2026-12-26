# Part 10 — own equivalents: behaviour spec + design (2026-12-26)

Spec source: parent brief only (behaviour areas listed there). No upstream
or Majium code, names, constants, config keys, or assets consulted.
Upstream mod names appear only in LICENCE-LOG.md as factual licence rows,
never in code. Saturn: skipped by instruction — no behaviour implemented,
no code, logged as skipped in GAPS/LICENCE-LOG.

## Areas and behaviour to preserve (first principles)

1. Entity occlusion/distance culling: entities fully hidden behind opaque
   geometry, or beyond a configured render distance, need not be drawn.
   Must never hide: exempt entities (e.g. glowing/outlined, boss, the
   local player, entities very close), entities when the probe errors
   (fail-open = draw), entities when the feature gate is off.
2. Misc client optimisations: particle density control, toast (popup
   notification) limiting/coalescing, weather (rain/snow) render density.
   Defaults must preserve vanilla-like behaviour; reductions are opt-in.
3. Extra video settings options: additional toggles/sliders beyond the
   core renderer settings, in one settings holder with sanitising clamps,
   presets must NOT enable gameplay-changing throttles.
4. Spawn-chunk toggle: option to not keep spawn chunks loaded. Pure
   decision logic here; actual chunk loading is platform/server wiring.
   Default = keep loaded (vanilla behaviour). Opt-in only.
5. Entity render distance: distance cap scaled by entity size (large
   entities visible further), opt-in, default off (unlimited/vanilla).

## Design (own architecture)

- `com.arzh.vexor.culling`: `BoundsBox` (own AABB value), `EntityProbe`
  (immutable snapshot the caller builds per entity), `SightLineSampler`
  (caller-supplied occlusion query interface — platform implements raycast;
  core stays pure/testable), `EntityVisibilityArbiter` (decision order:
  gate off -> draw; exempt/near -> draw; beyond distance cap -> skip;
  occlusion probe with per-frame budget + short-TTL verdict cache with
  hysteresis so entities do not flicker at edges; any sampler exception
  -> draw, counted, gate trips after repeated failures),
  `RenderDistancePolicy` (size-scaled cap), `FeatureSwitch` (gate with
  failure latch), `DecisionCounters` (diagnostics).
- `com.arzh.vexor.client.render.extras`: `ClientExtrasSettings` (one
  holder, sanitise clamps, defaults vanilla-preserving, throttles
  default-off and excluded from presets), `ParticleBudgeter`
  (deterministic per-frame admission cap), `ToastQueuePolicy`
  (concurrency cap + duplicate coalescing window), `WeatherDensityPolicy`
  (density factor by quality level), `SpawnChunkPolicy` (pure keep/unload
  decision).
- Why this differs from upstream-style design: decision logic is a pure
  arbiter over immutable probes with an injected sampler, not mixins into
  entity rendering; caching is TTL+hysteresis on verdicts, budgeted per
  frame; extras are policy objects over settings, not scattered hooks.

## Constants derived

- Near exemption radius 8 blocks: inside half a section (16) the entity
  is unambiguously relevant; probing costs more than drawing.
- Verdict cache TTL 6 frames (~100 ms at 60 fps): long enough to amortise
  probes, short enough that movement un-hides promptly; hysteresis band
  2 blocks on the distance cap prevents edge flicker.
- Probe budget default 256/frame: bounded work; excess entities draw
  (fail-open) rather than stall.
- Particle cap default 0 = unlimited (vanilla); opt-in caps clamped
  100..100000. Toast concurrency default 0 = unlimited; coalesce window
  2000 ms (human re-read time). Weather density factors 1.0/0.5/0.25 by
  halving — chosen, documented, opt-in below FULL.
- Entity distance cap default 0 = off; when on, base cap scales with
  entity bounding-box diagonal, clamped 16..512 blocks (1..32 sections).

## Gaps

No Minecraft wiring: no entity render hook, no raycast sampler impl, no
particle/toast/weather hooks, no spawn-chunk server wiring, settings not
yet in screen/persistence. Runtime NOT_RUN.
