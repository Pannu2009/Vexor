# VEXOR renderer rc6 — 0.5.1-rc6 (runtime NOT_RUN, parity 0/18 accepted)

Own implementation; no Majium/Sodium/upstream code copied, no other mod's
name used as code identity. Naming incompatible mods in
`neoforge.mods.toml` dependency metadata is a declaration, not a
`provides`/impersonation claim (VEXOR provides nothing).

## What changed from rc5
1. **Dirty queue does real scheduling work.** rc5 drained a list and
   discarded it (observation only). rc6 intercepts vanilla
   `LevelRenderer.setSectionDirty`: while the scheduler is enabled the
   vanilla call is cancelled and the section is held (coalescing keeps
   the earliest dirty-since, generation bumps on re-dirty, optional (default OFF)
   6-neighbour propagation). Each render frame, up to the adaptive
   budget of held sections — nearest first, anything waiting >2s first
   (anti-starvation) — is re-issued to vanilla `setSectionDirty`.
   Vanilla still meshes and draws all terrain; there is no VEXOR
   mesh/buffer replacement.
2. **Never lose a dirty section.** Bounded store (8192): overflow
   evictions spill straight back to vanilla at mark time instead of
   being dropped. Disabling the scheduler/module flushes every held
   section to vanilla (checked on frame, tick, and next dirty event).
   Issue/flush are fault-isolated per section: a throw strands the
   failures for retry next frame/flush, and no `mark()` spill return
   is ever discarded (R6-13, fault-injection unit test).
   Hard max hold 1000 ms: overdue sections issue regardless of
   budget, budget floor is 4, and neighbour expansion defaults OFF
   (vanilla block-dirty already expands; on = up to 7x held) (R6-14).
   `allChanged` flushes first, then vanilla rebuilds everything.
   Client level unload flushes if the renderer is reachable, then
   clears with an epoch bump: the old level is discarded and the next
   level `allChanged`-rebuilds, so no stale terrain survives a
   dimension/world change. Any intercept error fails open (vanilla
   call proceeds). Re-issues are re-entrancy-guarded.
3. **Tick vs render-frame timing separated.** rc5 called its "frame"
   hook from `ClientTickEvent.Post` (20Hz), so the ~50ms tick interval
   pinned the adaptive budget at its floor. rc6 measures real
   render-frame intervals (`RenderFrameEvent.Pre`, EMA, pause samples
   >250ms ignored) for the budget; the client tick is lifecycle-only
   (disable/no-world flush checks) and never feeds the budget.
   `/vexor renderer` reports frames and ticks separately.
4. **Culling/batching labelled disconnected.** Entity/block-entity
   culling (ClientCulling) is connected as before. Renderer frustum
   section culling, face-culling rule, and batch planning in
   `RendererLogic`/`BatchingAdapter` have no frustum/draw-collection
   hook and their correctness contract (pixel-identical output vs
   vanilla) is not met, so they stay DISCONNECTED logic only — the
   summary, config text, and mod description now say so. No
   culling/batching claim is made for them.
5. **Leak fix.** `ClientCulling.probeLevel` held a strong static
   `Level` reference (discarded worlds retained). The occlusion probe
   now captures the level per call; no static Level remains there.

## Compat policy (single decision, consistent everywhere)
`CompatLogic` is the single source of truth, enforced by unit test +
`verifyJar` against `neoforge.mods.toml`:
- **HARD** (loader-blocked, `type="incompatible"` in toml): sodium,
  embeddium, rubidium, optifine, iris, oculus, euphoria_patcher,
  reeses_sodium_options, sodium_extra, chloride, saturn.
- **FEATURE_OVERLAP** (soft: loads, overlapping VEXOR module gated at
  boot, never declared in toml): entityculling, clumps,
  badoptimizations.
Docs, toml reasons, and CompatLogic reasons state the same policy.

## Honest state
Parity accepted **0/18**. Runtime **NOT_RUN** for rc6 (CI compile/test
only until Ajay boots the exact jar). No FPS, superiority, or
compatibility claim. Eligible swarm sections integrated remain
12/17/22/23 (22 batching dormant/disconnected, 12 worldgen dormant);
the other 21 sections stay provenance-isolated pending Section 7.4
rulings — integrating them without eligibility would not be safe or
honest, so rc6 does not. This is a release candidate, not a final:
final naming is not justified while runtime is NOT_RUN and parity is
0/18.

Ajay runtime test: boot, world, `/vexor renderer`, place/break blocks
(terrain updates next frames, no stale blocks), toggle
renderer_scheduler off mid-pending (flush, terrain still updates),
dimension change, save/reload, remove/re-add.
