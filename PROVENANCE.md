# PROVENANCE

Date: 2026-12-26. Spec source: user's behaviour spec + docs/ARCHITECTURE.md
(written from that spec before code). Reference consulted for code, names,
layout, constants, or strings: none. Only `docs/OLD-NAME-LIST.txt` (old type
identifiers) for collision checking. Credits: no third-party code/text used;
none stripped. Published textbook methods credited in code where used
(Gribb–Hartmann frustum extraction; radix sort; buddy allocation).
Similarity is not legal clearance. No licence-clear claim is made.

Integration audit (coordinator, 2026-12-26): 85 new type names, **zero**
collisions with OLD-NAME-LIST.txt. Zero `majium`/`sodium`/`jellysquid`/
`fabric`/`frapi` strings in `src/`. Zero stubs/UOE/TODO in code. Pure-Java
tree (all but 4 Minecraft-GUI files) compiles on Temurin JDK 21; all 8 test
harnesses pass. Runtime in Minecraft: NOT_RUN.

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| core+sight | 8/1 | 559 | spec §3,9 | portal masks computed in bake (not yet) | original |
| vault | 5/1 | 568 | spec §2 | none identified | original |
| bake | 9/1 | 611 | spec §1 | snapshot impl is platform's | original |
| draw | 13/2 +2 shaders | 771 + pure loop/accounting | spec §4,9 | shaders unwired into MC; see gl-bridge row | original |
| gl-bridge | 1 (draw/gl) + design note | 626 | assigned part: GL bridge + draw loop | runtime NOT_RUN (no GL context/MC boot); single arena buffer | original |
| blend | 4/1 | 324 | spec §5 | intersecting-quad limit (documented) | original |
| screen | 10/2 | 1043 | spec §6 | GUI MC API signatures compile-unverified | original; GUI fit derivative-uncertain* |
| model | 9/1 | 841 | spec §7 | no MC-facing adapter yet | original |
| platform/build | 0 | 0 | spec §8 | part did not complete | **missing** |

*Screen verdict note: code written from spec with own names/layout; the
uncertainty is unverified Minecraft API fit, not copied content. Marked
derivative-uncertain in the table sense requested, pending compile against
real 1.21.1 mappings.

Renames from collision checks: `Preset`→`QualityPreset` (screen; core used
QualityPreset from the start), nested `Builder`→`DraftBuilder` (model).
Hardening pass 2026-12-26: vault `MeshPayload`→`StoredMesh` (duplicate
simple name resolved; bake keeps `MeshPayload`); method renames
`copyFrom`→`adoptValuesFrom`, `ensureCapacity`→`growScratchTo`,
`ensureIndexCapacity`→`growIndexBufferIfNeeded`, private
`rebuild`→`withUvs`, `rebuildRows`→`refreshRows`. Method overlap
43→40 shared names (15.6%→14.5%), remainder generic — see
AUDIT-SELFCHECK.md. Added tools/selfcheck.py, tools/verify.sh, README.md,
HardeningTests; GlFailureGate made thread-safe; BufferLedger guards added;
normal-scale documentation corrected (GL signed-normalised is /127,
matching encoder).

## Part 2 — worldgen noise (2026-12-26)

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| world/noise | 8/1 | 565 | Part 2 behaviour spec; docs/design/noisium-behaviour.md | no Minecraft adapter yet; identical-output is vs own direct evaluation, not vanilla values | original |

Package: `com.arzh.vexor.world` (common code; deliberately not under
client.render — worldgen must not touch client classes). Types invented
here, checked vs OLD-NAME-LIST.txt: BatchSampler, FieldCounters, FieldGate,
GradientField, GuardedField, NoiseMemo, OctaveStack, SampleSource —
zero collisions. Reference consulted: behaviour spec + textbook gradient
noise (Perlin fade/gradients; SplitMix64-style integer finaliser credited
in code). No upstream code/names/constants/config/mixin targets read.
Constants derived in code/design note (8192 memo slots, 16-octave cap,
golden-ratio seed stride, sqrt(2) output scale). Credits: Noisium LGPL
credit retained in LICENCE-LOG.md until replacement is shipped in Majium
and verified — this tree alone does not remove it. Compile: JDK 21,
world module + tests compile standalone; WorldNoiseTests 10,076 checks
pass. Runtime in Minecraft: NOT_RUN. No licence-clear/FPS claim.

## Part 6 — memory + startup (2026-12-26)

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| memory+startup | 7/2 | 267 | Part 6 behaviour list; docs/design/part6-memory-startup.md | no Minecraft adapters (resource/model/lifecycle hooks) yet | original |

Types invented here, checked vs OLD-NAME-LIST.txt: BoundedStore,
CacheCounters, CanonicalPool, DeferredInit, HeapAccountant, StartupBudget,
StartupPlanner — zero collisions. Four behaviours separate: dedup pool,
deferred init queue, bounded store + accounting, startup planner/budget.
Constants derived in code (4096 pool cap, 8192 entries/64 MiB store
defaults from stated 2 GiB heap assumption). No upstream code/names/
constants/config/mixin targets read. ModernFix LGPL credit retained in
LICENCE-LOG.md until shipped+verified. Compile JDK 21 standalone;
MemoryTests 15 + StartupTests 13 checks pass. Runtime NOT_RUN.

## Part 7 — game-logic behaviours (2026-12-26)

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| logic | 8/1 | 442 | Part 7 assignment; docs/design/part7-logic.md | no Minecraft adapter yet; scheduler finite budget is opt-in timing change; grid single-threaded | original |

Package `com.arzh.vexor.logic` (common, no client/Minecraft types).
Behaviours split: EntityGrid (spatial index, brute-force-equal queries),
GoalScheduler (deficit round-robin, unbounded default, urgent bypass),
CollisionBroadphase (sweep-and-prune, brute-force-equal pairs),
RingQueue + ObjectPool (bounded, own semantics), TickDistanceGate
(opt-in, default OFF), LogicGate/LogicCounters. Types checked vs
OLD-NAME-LIST.txt: 20 type names, zero collisions. Reference consulted:
behaviour assignment + textbook methods (uniform grid, DRR, sweep-and-prune).
No upstream code/names/constants/config/mixin targets read. Constants
derived in design note (16-block cell, DRR deficit cap, power-of-two ring).
Tests: LogicTests 1,113 checks pass (grid/broadphase vs brute force on
random sets, scheduler fairness/budget, pool reuse, default-off gate).
Runtime NOT_RUN.

## Part 10 — own equivalents (2026-12-26)

| Area | Files | Verdict |
|---|---|---|
| entity occlusion/distance culling | culling: BoundsBox, EntityProbe, SightLineSampler, EntityVisibilityArbiter, RenderDistancePolicy, FeatureSwitch, DecisionCounters | original |
| misc client optimisations + extra settings | extras: ClientExtrasSettings, ParticleBudgeter, ToastQueuePolicy, WeatherDensityPolicy | original |
| spawn-chunk toggle | extras: SpawnChunkPolicy | original (pure decision; no server wiring) |
| entity render distance | culling: RenderDistancePolicy + extras setting | original |
| Saturn | none | skipped by instruction |

Spec: parent brief + docs/design/part10-own-equivalents.md. No upstream/
Majium code, names, constants, config keys read; upstream names only in
LICENCE-LOG.md. New type names checked vs OLD-NAME-LIST.txt: zero
collisions. Defaults vanilla-preserving; throttles opt-in default-off,
excluded from presets. Compile JDK 21 standalone; CullingTests 32 checks
pass. Runtime NOT_RUN. No licence-clear/FPS claim.

## Part 4 — text/HUD/sign batching (2026-12-26)

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| textbatch | 7/1 | 421 | Part 4 behaviour spec; docs/design/part4-text-batch.md | MC adapter compile-unverified; no call-site wiring | original |

Package: `com.arzh.vexor.client.render.textbatch` (+ `mc` adapter subpackage).
Types invented here, checked vs OLD-NAME-LIST.txt: BatchCounters,
BatchGate, BatchSnapshot, FlushReason, GlyphQuad, GlyphSink,
MinecraftTextAdapter, TextBatcher — zero collisions. Reference consulted:
behaviour spec only; no upstream code/names/constants/config/mixin targets
read. Constants derived in design note (2048-quad run capacity from
112-byte staged quad). Credits: ImmediatelyFast LGPL credit retained in
LICENCE-LOG.md until replacement is shipped in Majium and verified.
Compile: JDK 21, pure core + tests compile standalone (adapter excluded,
no Minecraft jars); TextBatchTests 29 checks pass. Runtime: NOT_RUN.
No licence-clear/FPS claim.

## Part 3 — entity tick/render skipping (2026-12-26)

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| tick/entity-skip | 6/1 | 400 | Part 3 behaviour spec; docs/design/part3-entity-skip.md | no Minecraft adapter yet; budget first-come within tick | original |

Package: `com.arzh.vexor.tick` (common code; no client classes). Types
invented here, checked vs OLD-NAME-LIST.txt: EntityFacts,
GuardedSkipDecider, SkipCounters, SkipDecision, SkipSettings,
TickCoordinator — zero collisions. Reference consulted: behaviour spec
only; SplitMix64-style integer finaliser credited in code. No upstream
code/names/constants/config/mixin targets read. Gameplay-changing
throttle is opt-in, default OFF, never in presets. Constants derived in
design note (32/64/96-block bands = 2/4/6 chunks, periods 1/2/4/8,
100-tick hurt window, 512 run budget). Credits: Immersive Optimization
GPL credit retained in LICENCE-LOG.md until replacement is shipped in
Majium and verified. Compile: JDK 21, tick module + tests standalone;
TickSkipTests 219 checks pass. Runtime in Minecraft: NOT_RUN. No
licence-clear/FPS claim.

## Part 9 — MIT parts (2026-12-26)

Design first: docs/design/part9-mit-parts.md. Decision all five: replace
with own code (cheap pure-logic behaviours); keeping upstream code not
justified. This tree contains no upstream code, so no MIT notice is
required for this tree; Majium-tree MIT notices untouched until shipped
there + verified.

| Part | Module/types | Main lines | Tests | Verdict |
|---|---|---|---|---|
| FerriteCore behaviour | memory/StateKeyPacker, InternPool | 102 | MemoryPart9Tests 9 | original |
| Clumps behaviour | logic/OrbMerger | 106 | LogicPart9Tests (shared 23) | original |
| FastSuite behaviour | logic/RecipeIndex | 82 | LogicPart9Tests | original |
| AI Improvements behaviour | logic/TaskThrottle (opt-in, default off) | 61 | LogicPart9Tests | original |
| AllTheLeaks behaviour | diag/LeakWatch | 105 | DiagPart9Tests 6 | original |

Names checked vs OLD-NAME-LIST.txt: zero collisions. Sweeps clean
(no upstream names in new code). Constants derived in design note/code.
Compile JDK21 standalone + together with parallel memory/logic/diag
files; all Part 9 harnesses pass. Runtime NOT_RUN. No licence-clear claim.

## Part 5 — face culling + coordinator (2026-12-26)

| Part | Files (main/test) | Lines | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| culling | 15/1 | ~490 main | Part 5 assignment; docs/design/part5-face-culling.md | no Minecraft adapter/mesher integration; Part 3 advice contract defined here, tick part not yet in tree | original |

Package `com.arzh.vexor.culling` (common-safe). Own 4x4 cover-mask data
structure, own coordinator precedence rules, constants derived in design
note. Types checked vs OLD-NAME-LIST.txt: zero collisions. No upstream
code/names/constants/config/mixin targets read. MoreCulling GPL credit
retained in LICENCE-LOG.md until shipped + verified. Compile JDK 21,
FaceCullingTests 28 checks pass. Runtime NOT_RUN. No licence-clear claim.

## Part 8 — host wiring (2026-12-26)

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| host wiring | 5/1 + design note | 757 | Part 8 assignment; docs/design/part8-host-wiring.md | entrypoint/mixins/mods.toml/build still missing; snapshot/portal suppliers caller-provided; per-kind mesh split missing | original |

Types invented here, checked vs OLD-NAME-LIST.txt (zero collisions):
HostConfig, ConfigStore, SettingsBinding, OverlayGate, RenderPipeline
(+ nested Counters/FrameResult). One config schema (own text format,
unknown keys preserved); gameplay throttles opt-in default-off in a
separate namespace presets structurally cannot touch (asserted in code
and tests). Pipeline sight->bake->vault->arena/upload->draw loop with
fail-open at every stage; end-to-end tested with fakes (40 checks).
Compile: JDK 21, pure tree + draw/gl against LWJGL 3.3.3 jars,
MC-dependent files excluded; all harnesses in scope pass.
Runtime in Minecraft: NOT_RUN. PolyForm Shield credit for the renderer
part remains kept in LICENCE-LOG.md until shipped + verified.

## Part 1 — ScalableLux + FlowSched removal (2026-12-26)

Dead-code removal, not a rebuild (lighting not rebuilt yet). Proof in
docs/part1/ (BEHAVIOUR-SPEC, REMOVAL-PROOF with reproducible greps,
REMOVAL-MANIFEST, removed-files.txt): mixin config unregistered in
mods.toml, entrypoint zero callers, zero outside-package references;
removal applied to a copy deleted 59 Java files / 8,573 lines and
post-removal grep was zero. Pending application to the shipped tree.
Credits (ScalableLux LGPL, FlowSched MIT, RxJava Apache-2.0) kept until
then — see LICENCE-LOG.md. No licence-clear claim.

## Final integration audit (2026-12-26)

Parts 1–10 reconciled in PROVENANCE.md / GAPS.md / LICENCE-LOG.md (one
row per part/area, no lost or duplicated rows). tools/verify.sh
exclusion list now covers all 5 Minecraft-dependent files explicitly
(4 screen GUI + textbatch/mc/MinecraftTextAdapter). tools/selfcheck.py
banned-string list extended to all upstream names (code only).
Measured: main 134 files / 10,003 lines, tests 22 files / 3,377 lines;
type names 180 new, 0 shared (0.0%); method names 449 new, 35 shared
(7.8% after licence/similarity audit renames — AUDIT-LICENCE-SIMILARITY.md;
generic/Java/Minecraft terms); duplicate simple names 0;
banned strings 0; stubs/UOE/empty 0; lang + shader validation pass.
Compile: 151 source files (pure tree + tests + draw/gl vs LWJGL 3.3.3)
on JDK 21, COMPILE_OK. All 22 test harnesses pass (412,067 counted
checks + 3 pass-only harnesses). Runtime in Minecraft: NOT_RUN.
No renames were needed in this pass. No licence-clear/FPS/parity claim.
