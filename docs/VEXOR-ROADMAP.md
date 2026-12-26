# VEXOR — Roadmap

**VEXOR — Unleash the Performance. Performance without compromise.**
Minecraft 1.21.1 · NeoForge · Java 21 · Repo: https://github.com/Pannu2009/Vexor
Roles: ChatGPT project lead/architecture reviewer · Majhail primary implementer (technical/GitHub) · (Claude removed from active workflow 2026-12-25) · Ajay owner/in-game tester.

## Core rules
Full Majium feature parity (18, see FEATURE-PARITY.md), no reduced set. Independent architecture/implementation, clean-room. Correctness/stability before performance claims. Every subsystem: purpose + acceptance criteria. Benchmark important changes vs Majium Build 42 (0.7.9-shahid). Low-end hardware first (Acer A115-31, 3.6 GiB usable, 2-core class, heap -Xmx1536m). No temporary fix sold as permanent. No unverified/fabricated results. Code review + testing + compatibility per subsystem. Anything behind target gets improved, not excused.

Majium stays private/separate, never renamed into VEXOR, never copied. VEXOR provides nothing fake (no `provides sodium/indium` unless really implemented).

## Phases 0–9

### Phase 0 — Clean foundation (current)
Clean repo, licence decision pending Ajay, CREDITS/PROVENANCE/clean-room rules first commit, module skeleton, config/feature-flag/profiler/watchdog shells, CI verifyJar (one [[mods]], no nested jars, no upstream packages, mixin↔class match), benchmark scaffold linked.
**Gate M0 Clean Boot:** CI jar boots menu+world alone, one mod entry, removing VEXOR harms no world. NOT_RUN yet — no VEXOR build exists.

### Phase 1 — Benchmark & measurement (parallel, never blocks all)
Capture harness (metrics/correctness/screenshot per rep), fixed worlds/seeds/settings, 5 valid reps, correctness gate before perf, A/A noise ≤5% CV. 117 tests currently BLOCKED/NOT_RUN.
**Gate M1 Trusted Baseline:** repeatable ±5%, vanilla + Majium Build 42 baselines stored with hashes. Broken-render baseline = INVALID_BASELINE.

### Phase 2 — Safe wins + shell
Presets INFERNO/EMBER/OVERLORD (plain words beside demonic names), FPS Box, small skips (empty particle/toast/tutorial/FOV/debug), XP orb merge, distance tiers, config/GUI solid panels no blur, autosave.
**Gate M2:** visually vanilla at defaults, presets apply/undo, one measurable low-end gain or feature default-off.

### Phase 3 — Culling engine
Entity/BE occlusion ray fail-open, leaf face, particle budget, distance hysteresis, exemptions (players/glowing/nameplate/boss/ridden/leashed).
**Gate M3:** zero false culls in scenes, gain in dense scene, no sparse regression.

### Phase 4 — Tick / world / memory
Allocation cuts, POI/brain event-driving, recipe cache, memory dedup/interning, lazy startup, leak guards, worldgen allocation (seed-parity hash), lighting scheduling only (vanilla propagation), spawn-chunk policy opt-in default off.
**Gate M4:** identical tick/worldgen/light outcomes, no dark chunks, dedicated server boots, memory budgets held, zero swap growth.

### Phase 5 — Renderer Stage 1 (vanilla-preserving)
Dirty-section coalescing, rebuild priority+ageing, frame/upload budgets, 1 builder thread on 2 cores, diagnostics. Vanilla still meshes.
**Gate M5a Renderer Proof:** ATM10 Lite correct (no invisible sections), fluids/glass/leaves/Create correct, p95/p99 not regressed.

### Phase 6 — Renderer Stage 2 + batching depth
Immutable section snapshots (workers never touch live world), own section store, own mesher model-blocks with per-section vanilla fallback, connectivity conservative, translucent back-to-front, HUD/text/item batching pixel-identical.
**Gate M5b:** golden scenes match, fallback reasons logged, measured gain vs vanilla and parity-track vs Majium.

### Phase 7 — Large-pack compatibility
ATM10 Lite profiles P0–P6, removal list (Sodium/Iris/Euphoria/Reese's/Sodium Extra/Chloride), partial-overlap one-at-a-time verdicts, Fusion gate decision, safe mode.
**Gate M6 Pack-Safe:** supported config passes S1–S10, conflicts fail at loader with plain reason.

### Phase 8 — Public alpha/beta
README plain language, benchmark page honest limits, CurseForge/Modrinth only after gate, issue template with flags/log/modlist.
**Gate M7:** clean boot + benchmark + compat matrix + safe mode + rollback jar; claims = measured only.

### Phase 9 — Full parity, stable, ecosystem
All 18 parity rows accepted or explicitly re-scoped by Ajay+ChatGPT (light replacement, shaders/Iris, dedicated server, FRAPI only if proven), then VEXOR-tuned modpack around stable VEXOR.
**Gate M8/M9:** parity-accepted vs Build 42 (no unresolved WATCH/REGRESSION/INCONCLUSIVE on headline workloads), pack boots/plays without Majium.

## Dependency graph
```text
M0 Phase0 ─> M1 Phase1 ─> M2 Phase2 ─> M3 Phase3 ─> M4 Phase4 ─> M5a Phase5 ─> M5b Phase6 ─> M6 Phase7 ─> M7 Phase8 ─> M9 Phase9
                │             │             │             │              │
                └─ benchmark gates every phase (correctness first) ───┘
Parallel: compat research (2–7), branding/GUI (2–3), docs/provenance (all), server profiling (4+)
Forbidden parallel: renderer replacement before baseline; public release before corruption tests; modpack before alpha; new feature atop open crash/corruption bug.
```

## First milestone — Proof of Hellfire (~2 weeks calendar target, not a promise)
1. Clean pipeline: fresh repo CI jar boots alone, provenance started, Majium untouched.
2. Renderer proof inside vanilla: scheduling/budgets, correct in ATM10 Lite.
3. One real win + honest numbers: shell+culling+skips/XP, median-of-5 vs vanilla, ≥15% entity/particle scenes target, ≤2% empty regression, 30-min soak.
Kill/pivot: renderer correctness fails twice or needs copied structure → re-scope to companion optimizer beside Sodium. Decide then, not after months.

## Kill / pivot (global)
Kill feature/release: world/chunk corruption, copied code found, unrecoverable crash, gain inside noise, pack breakage without auto-disable, unprovable claim.
Pivot: renderer too large→VEXOR Core; culling unstable→distance/frustum only; lighting risky→vanilla light; pack weak→supported list; low-end gain small but stability real→sell 1% lows/RAM.
