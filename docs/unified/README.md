# VEXOR unified engine (original-architecture rebuild)

One original Minecraft 1.21.1 NeoForge optimisation engine, written from
behaviour specs with its own module boundaries, names, constants and
config schema. Personal/local first, no public release. Design notes
per part in `docs/design/` (Part 1 removal proof in `docs/part1/`);
provenance in `PROVENANCE.md`; honest gaps in `GAPS.md`; licence log in
`LICENCE-LOG.md`; reproducible audit metrics in `AUDIT-SELFCHECK.md`.

Gameplay-changing throttles are opt-in, default OFF, and structurally
excluded from presets. Every feature has a gate, fail-open path and
diagnostics counters. Common code never touches client classes.

## Unified status by part (2026-12-26)

| Part / area | Implemented | Partial | Missing |
|---|---|---|---|
| 1 ScalableLux + FlowSched | dead-code proof + removal on copy (59 files / 8,573 lines, zero-ref grep) | — | apply to shipped tree, compile/boot there; lighting rebuild |
| 2 Noisium (world noise) | gradient noise, octaves, memo, batching, fail-open | — | Minecraft adapter; vanilla-value equivalence (separate decision) |
| 3 Immersive Optimization | entity tick/render skip coordinator, exemptions, opt-in default-off | budget first-come | Minecraft adapter, occlusion input |
| 4 ImmediatelyFast | text/HUD/sign batching core, order-exact, fail-open | MC adapter compile-unverified | call-site wiring |
| 5 MoreCulling | face-cover judge + one culling coordinator, fail-open | — | MC adapter, mesher consumption |
| 6 ModernFix | dedup pool, deferred init, bounded store/accounting, startup planner | — | MC lifecycle/resource adapters |
| 7 Lithium | entity grid, goal scheduler, collision broadphase, collections, tick gate (opt-in) | — | Minecraft adapter |
| 8 Sodium renderer/settings | original renderer (sight/vault/bake/draw+GL bridge/blend/screen/model), host pipeline, one config system + persistence, presets Fastest/Balanced/Best Video, perf overlay logic | screen GUI + text adapter compile-unverified; per-kind mesh split missing | actual mesher, portal-mask producer, MC model adapter, entrypoint/mixins/mods.toml/build |
| 9 MIT parts (FerriteCore, Clumps, FastSuite, AI Improvements, AllTheLeaks) | own pure-logic cores for all five | — | Minecraft adapters |
| 10 Own equivalents (EntityCulling, BadOptimizations, Sodium Extra, Chloride, Ksyxis) | culling arbiter, particle/toast/weather policies, extra settings, spawn-chunk policy | — | MC hooks/wiring |
| Saturn | — | — | skipped by instruction |

## Totals (measured, tools/selfcheck.py)

- Main: 134 Java files, 10,003 lines. Tests: 22 files, 3,377 lines.
- Type names: 180 new, 0 shared with old-tree list (0.0%).
  Method names: 449 new, 35 shared (7.8%, generic/Java/Minecraft terms;
  see AUDIT-LICENCE-SIMILARITY.md).
- Duplicate simple type names: 0. Banned upstream strings in code: 0.
  Stubs/UOE/empty files: 0. Lang keys + shader uniforms validated.

## Compile and test

```bash
JAVA_HOME=/path/to/jdk21 \
LWJGL_JARS=/path/lwjgl.jar:/path/lwjgl-opengl.jar \
bash tools/verify.sh
python3 tools/selfcheck.py   # audit metrics, stdlib only
```

`verify.sh` compiles 151 source files (pure tree + tests + `draw/gl`
when LWJGL jars are provided), runs all 22 test harnesses
(412,067 counted checks + 3 pass-only harnesses, all passing), and
fails loudly. The 5 Minecraft-dependent files (4 screen GUI +
`textbatch/mc/MinecraftTextAdapter`) are excluded explicitly: no
Minecraft jars are in this tree and their API signatures are
compile-unverified (see GAPS.md).

## Honest status

Runtime in Minecraft: **NOT_RUN**. Remaining hard gaps: actual mesher,
portal-mask producer, Minecraft adapters (model, worldgen, entity,
text, lifecycle), entrypoint/mixins/mods.toml/build files,
per-surface-kind mesh split, Part 1 removal application to the shipped
tree. Nothing above is stubbed or claimed done. Credits for every
upstream part stay in `LICENCE-LOG.md` until that part is shipped and
verified. No licence-clearance, FPS, or parity claim is made anywhere
in this tree. Verdict: original-shaped, simplified, incomplete —
pure-logic cores implemented and tested, in-game integration missing.
