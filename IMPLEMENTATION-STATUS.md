# VEXOR — Implementation Status

Updated 2026-12-25 (rc6 section below; older milestone sections are dated history). Honest state only: if it is not recorded here as done
and verified, it is not done.

## Current build: 0.5.1-rc6 (runtime NOT_RUN, parity 0/18 accepted)

- Renderer scheduler does real work: intercepts setSectionDirty, holds
  sections (coalesce/neighbour/generation, bounded 8192 with
  spill-to-vanilla on overflow), re-issues nearest/oldest-first within
  a real render-frame budget; disable/allChanged/unload flush, never
  lose dirty, vanilla meshes. Tick vs frame timing separated (rc5
  tick-as-frame bug fixed). Renderer culling/batching DISCONNECTED,
  labelled as such. ClientCulling strong-static Level leak removed.
- Compat single decision: CompatLogic HARD == toml incompatibles,
  FEATURE_OVERLAP soft-gated, test + verifyJar enforced.
- Eligible sections 12/17/22/23 only; 21 isolated pending 7.4 rulings.
- Detail: docs/RENDERER-RC6.md. No FPS/superiority claim; not a final
  release while runtime NOT_RUN and parity 0/18.

## Team

- **Ajay** — owner and in-game tester (final decisions, runtime sign-off).
- **ChatGPT** — project lead and architecture reviewer.
- **Muse** — implementer.

## Licence

**All Rights Reserved** (Copyright (c) 2026 Ajay Pannu). No open-source
licence has been granted. Majium remains a separate, private project and is
not part of VEXOR; no Majium code or assets are used here. See
`PROVENANCE.md` and `CREDITS.md`.

## Current milestone: M3 (0.1.1 review-fix build, runtime NOT_RUN) — clean boot skeleton

Goal: a jar that builds in CI, boots to menu and world alone, loads on a
dedicated server without client classes, handles missing/corrupt config by
falling back to safe defaults, and can be removed and re-added without
harming a world.

**M0 contains no optimization.** No renderer, culling, tick, memory, or
batching changes; no mixins; no GUI, presets, or FPS display; no blocks,
items, entities, or world data; no gameplay, visual, or performance effect.
Config, feature-flag, profiler, watchdog, and diagnostics exist as inert
shells only. Performance work begins in later milestones, behind benchmark
gates.

### M0 checklist

- [ ] Repository skeleton committed (single Gradle project, one mod entry)
- [ ] README, CREDITS, PROVENANCE, IMPLEMENTATION-STATUS in repo
- [ ] CI build passes from a clean checkout; jar verified (one `[[mods]]`
      entry, no nested jars, no `provides`, version matches metadata)
- [ ] Runtime boot test by Ajay on the exact CI jar (menu, world,
      dedicated server, config fallback, removal/re-add)
- [ ] M0 gate signed off by Ajay + ChatGPT

## Verification state

| Area | State |
|---|---|
| Runtime (in-game boot) | **NOT_RUN** |
| Benchmarks | **NOT_RUN** — no VEXOR performance numbers exist |
| Compatibility (modpacks, other mods) | **NOT_RUN** |
| CI build | Recorded per-commit in CI; CI alone never passes M0 |

No jar has been booted in-game yet, so there are no runtime results, no FPS
figures, and no compatibility claims. Numbers from any other project
(including Majium) are not VEXOR results and must not be presented as such.

## What does not exist yet

Optimization features of any kind, a public release, CurseForge/Modrinth
pages, shader support, and dedicated-server performance features. Each
arrives only in its own milestone, after its correctness and benchmark
gates pass.

## Next step

Finish the M0 skeleton, get a clean CI jar, and have Ajay run the runtime
boot checklist on that exact jar. Only after M0 sign-off does optimization
work begin.

## M0 delivery 2026-12-25
- Commits: dcc7e38 docs/licence, b4b1dae skeleton, 58117c3 CI+wrapper, d4bfb54 CI tarball fetch (SHA-256 repo breaks actions/checkout).
- CI run 51883636606 success: gradle clean build verifyJar, unit tests passed in build.
- Jar vexor-0.0.1-m0.jar 22392 bytes sha256 13eb01f0a23882db81acba32210d6839caef82e7b249f5d0a682f8454427fd89, 31 entries, one [[mods]] vexor, no nested jars, no provides.
- Runtime NOT_RUN: menu/world/save/reload/removal/dedicated-server await Ajay boot of exact SHA. M0 not passed until then.
- No public release build published; CI artifact only.

## M2+M3 delivery 2026-12-25 (0.1.0-m3)

First feature set, own code (provenance eligibility OPEN; no clean-room claim). Runtime **NOT_RUN** until Ajay boots
the exact jar SHA; no FPS claims. Benchmarks still NOT_RUN (M1 incomplete).

Implemented (config-gated, fail-open, early-kill/safe-mode gated):
1. Entity occlusion culling — hide entities fully behind opaque full cubes
   (5 sample rays, staggered budgeted rechecks, exemptions: players, glowing,
   visible nameplates, bosses, projectiles, TNT, boats/minecarts). Default ON.
2. Distance culling — mobs + block entities, default 80 blocks, hysteresis,
   whitelist, same exemptions. Render only; ticks untouched.
3. Small skips — empty (null) particle spawn skip, FOV-effect skip when the
   setting is off (vanilla already returns exactly 1.0 there), tutorial skip
   toggle (default off). Empty debug-renderer skip: **NOT_DONE** — no provable
   "nothing enabled" check without shadowing many private fields.
4. Toast/popup hide toggle (default off) and rain/snow visual toggle
   (default show). Weather itself untouched.
5. XP orb merging — server-side, every 20 ticks, bounded scan, value cap,
   total XP preserved exactly, spawn-before-discard. Default ON.
6. Painting/item-frame back culling when strictly behind. Sign-text-only
   culling: **NOT_DONE** — no safe API to skip only sign text without also
   removing the sign board; signs still get block-entity distance culling.

Known limitations: occlusion uses mid-height samples only (tall entities
poking above a wall at head height may hide if mid-body is covered — recheck
stagger is 4-7 ticks); merged XP orbs are fresh orbs (age/motion reset);
hidden toasts are dropped, not queued; mixin injectors are fail-soft
(defaultRequire 0), so a changed vanilla signature disables that feature
instead of crashing — runtime boot must confirm each feature actually fires.


## 0.1.1 independent-review fixes
XP count preservation, displayTest, occlusion fail-open, cache level-clear, BE/named/passenger exemptions, LICENSE in jar. Runtime NOT_RUN.

## Audit corrections 2026-12-25 (0.4.1-rc2, M8 RC NOT approved)
- Verified remote history: 348767ca is in final history (head before
  this pass), after 69b909ba and c60b71ff.
- Compat single source (CompatLogic HARD == toml incompatibles,
  overlaps gated at boot), verifyJar block parsing (incompatible
  declaration is not Sodium impersonation; no provides key, no Sodium
  classes), honest "no renderer replacement yet" wording.
- XP invalid-count/overflow rejection, revalidation, destination
  LOS/full-block safety, bounded rotating scan. Occlusion rotating
  probe budget (no starvation), allocation-free samples/probe.
  Per-field config persist + slider debounce (wholesale removed).
  Safe-mode registry accuracy + per-module reasons. Expanded culling
  exemptions. Mixin log-once diagnostics + /vexor diagnostics.
  Worldgen bound docs/code agree (deferrable only).
- Adaptive engine WIRED: hardware assessment, ModList per-mod
  heuristic evaluation, Fastest/Balanced/Best Video, confirmation
  diff, apply to VEXOR config only (per-field persist), undo +
  persisted undo file; Adaptive settings tab + /vexor adaptive.
  VRAM unknown/neutral; heuristic is not profiling.
- Parity matrix: exactly 18 rows, disconnected = NOT_IMPLEMENTED,
  renderer MISSING, light EXCLUDED v1, parity 0/18 accepted.
- Majium Build 42 reference: filename inventory only (see
  PROVENANCE.md exposure register); nothing copied/extracted.
- Runtime NOT_RUN, benchmarks NOT_RUN (M1 BLOCKED), no FPS/
  superiority/compatibility claims. M9 forbidden.

## Agent-2 P1 corrections 2026-12-25 (0.4.2-rc3, M8 RC NOT approved)
- Adaptive gate enforced in engine (safe mode/kill/compat blocks
  stage/confirm/undo, analyse read-only labelled); Balanced applies the
  analysis recommendation; staged diff exact + 120s expiry + cancel on
  re-analyse/screen close; undo restricted to applied fields, manual
  changes never clobbered.
- Config persist honest: verified save only, failures live-only +
  queued retry, debouncer keeps failed fields dirty.
- XP scan true bound: cursor, at most 8192 entities iterated/pass total
  incl. wrap; dimensions desynced; spawn revalidation.
- Mixin diagnostics cost-once (plain-boolean fast path); culling gates
  before exemption/registry work.
- Occlusion budget relabelled per-8ms-window (48 checks) + 8192 voxel
  probes/window hard cap + 128-block range cap, fail-open.
- CI tarball by exact commit SHA; verify-jar.txt stamps commit + run
  id/attempt; artifact named by SHA.
- Provenance per-subsystem register; T3 exposure graded per feature;
  Section 7.4 eligibility NOT established, ruling pending lead+owner
  (R2-09 open); clean-room claim softened accordingly.
- Parity 0/18 accepted, row 14 PARTIAL. Runtime NOT_RUN, benchmarks
  NOT_RUN (M1 BLOCKED), no FPS/superiority/compatibility claims.
  M9 forbidden.

## Swarm integration wave 1 (0.4.3-rc4 historical, M8 NOT approved)

- Provenance gate applied hard: only eligible-declared sections
  12/17/22/23 integrated; 21 sections isolated (provisional /
  weaker-evidence / hold) pending Section 7.4 rulings. See
  docs/SWARM-INTEGRATION.md.
- 17 scan wired into AdaptiveEngine analysis (read-only enrichment);
  23 immersive Phase A render-only, opt-in default OFF, settings
  toggle + persistence; 12/22 dormant adapters with lifecycle
  cleanup, no toggle, not parity.
- Renderer replacement still missing; light replacement excluded v1;
  parity 0/18 accepted; runtime NOT_RUN; M1 baselines BLOCKED;
  no FPS/superiority claims; M9 forbidden.

- R3 review fixes in 0.4.3-rc4 (historical): XP duplication P0 (cursor wrap)
  fixed + regression tests; config spec.save() disk write; stray
  clean-room wordings removed (eligibility still OPEN); cheap P2s
  (undo retention, dirty-field reload guard, particle label, BE id
  cache, BadOptimizations gating). See docs/DEFECT-REGISTER.md.
