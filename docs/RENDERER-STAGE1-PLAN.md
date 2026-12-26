# VEXOR — Renderer Stage 1 Detailed Plan (Phase 0 correction)

Plan only, NOT_RUN, no code. Detail files: `RENDERER-STAGE1-DIRTY-TRACKING-AND-REBUILD-SCHEDULING.md`, `RENDERER-STAGE1-BUDGETS-THREADING-FALLBACK.md`, `RENDERER-STAGE1-CORRECTNESS-AND-PERFORMANCE.md`.
No independent mesher/section store/snapshot until Stage 1 correctness gate passes (six-condition gate in dirty-tracking file).

## Scope lock
Vanilla-preserving scheduling only: observe/coalesce section-dirty requests, pace release into vanilla. Vanilla meshes, visibility, translucent sort, GPU buffers, uploads, workers. No visual change intended. Honest hypothesis: vanilla 1.21.1 already has priority batch queues; S1 gain may be inside A/A noise — then holding defaults off or is removed. Initial section compile bypasses dirty ingress, so S1 cannot claim faster teleport loading, only no-worse. Uploads paced indirectly via dispatch, no direct upload gate.

## Dirty tracking
Pure Java scheduling core (no Minecraft imports) + thin client/mixin adapter. Section identity = packed coordinates (own layout) + level/view generation, never render-section object identity (vanilla grid reused). Bounded registry, fail-open overflow bypass to vanilla. Render-thread confinement, bounded MPSC ring 1024 for off-thread marks. Audit invariant: accepted = dispatched + pending + handedToVanilla. No lost dirty section.

## Rebuild scheduling
Five lanes CRITICAL bypass → BACKGROUND (budgets file P0–P3 buckets), deadline ageing, starvation bound, load-adaptive coalescing (idle = next-frame, no added latency; burst = pacing), debounce by bucket with hard caps, frame pass count+time caps, vanilla backlog counters as admission feedback. Observe-only mode first. Eight spike questions (single ingress, neighbour funnel, sweep timing, backlog cost, lifecycle order…) answered against pinned 1.21.1 mappings before active holding.

## Work budgets / threading (2-core, 3.6 GiB, -Xmx1536m; starting budgets, benchmark must prove/correct)
Zero new threads; cap in-flight vanilla compiles at 1 via dispatch permits, formula clamp(cores-2,1,4). Whole-mod background slot 1 on 2 cores, renderer first claim; pause non-urgent under integrated-server MSPT pressure. Render slice ≤0.25ms p95; upload ≤1.5ms AND ≤4 sections AND ≤2MiB/frame (drop byte cap if hook cannot observe bytes, never estimate). Progress guarantee ≥1 dispatch + ≥1 upload/frame past budget. Registry ≤16384, retained ≤4MiB, zero steady render-thread allocation. Modes steady/catch-up/loading/emergency/server-heavy with hysteresis; one bounded AIMD knob upload 0.5–2×.

## Vanilla fallback / failure recovery
Fail-open reconciled with fail-loud: mixin/load failure disables renderer, falls back vanilla, logs loudly, settings shows disabled; must not crash or leave holes. Per-section fallback reason-coded; subsystem pass-through drains pending to vanilla exactly once, in-flight finish, generation counter, memory released, plain reason, latched session no flapping. Kill switches early.properties > TOML/preset > compat > runtime; renderer enable restart-only unless runtime switch passes golden tests. Exceptions 3/60s → fallback; invariant violation immediate; OOM release+fallback never swallow; crash-loop 2 unclean exits → S1 off next launch; dimension/reload drain. Known Sodium/Iris/Sodium Extra/Chloride conflicts fail at loader plain reason before S1 in pack. Never provides sodium/indium.

## Correctness tests
Settled identical picture + bounded staleness. L1 unit U01–U12; L3 golden V01–V12 (fluids, glass/leaves, Create NOT_RUN if absent, cave light, border, ATM10 Lite zero invisible) ≥99.9% unmasked pixels exact, no diff blob >64px, human review, settle = queue empty + 30 rebuild-free frames; L4 transient T01–T13 (edit ≤100ms, burst near ≤250ms p99, teleport/flight no near hole >1s, RD change, F3+A/T, border, churn starvation, dimension, kill switch); 30-min soak. Failure modes: lost flag, stale coalesce, dirty-during-rebuild, starvation, no-progress, priority inversion, unload race, neighbour miss, overflow, swallowed exception.

## Performance acceptance (M5a pass vs claim separate)
Pass: correctness green, median within ±2%/CI equivalence vs vanilla, p95/p99 ≤+3% screening, churn stutter not regressed, time-to-settled ≤vanilla+10%, near staleness ≤250ms p99, any section ≤5s, 1 in-flight, fail-open drills, no fallback normal soak. Steady-state parity expected; big steady gain = suspect mismatch. Claim gate: ≥10% p99 or ≥25% fewer stutters or ≥10% faster settle in named churn workload, CI excludes 0. Benchmark vanilla / VEXOR S1-only / Majium Build 42 SHA-pinned, identical settings, R≥5 interleaved, frame-time first. Build 42 invalid scenes: absolute VEXOR only, no percentage either direction; valid scenes whole-product target, S1 not gated beating whole Majium.
