# Beyond-Majium Backlog — 10/10-and-beyond targets (no claim without evidence)

Goal: measurable superiority over Majium Build 42 behaviour, proven by
benchmark/correctness evidence, never asserted ahead of it. Each item
needs problem/design/correctness gate/benefit metric/benchmark/rollback
before it counts. Parity first (0/18 accepted today); beyond items do
not substitute for missing parity rows.

1. Renderer Stage-1 scheduling with golden-scene correctness + p95/p99
   frame-time evidence vs Majium 42 on low-end hardware (row 1 gate).
2. Adaptive engine v2: measured frame-time feedback (not just hardware
   heuristic), per-setting A/B with automatic rollback on regression.
3. Occlusion v2: block-entity occlusion + temporal coherence metrics
   (false-cull count must stay zero in test scenes).
4. Compat intelligence: overlap gating coverage + conflict explanations
   proven against a real modpack matrix (ATM10 Lite first).
5. Continuous diagnostics: mixin-observed, budget starvation, config
   write and scan-cost counters exportable for bug reports.
6. Memory/startup: retained-heap and boot-time deltas measured, forced
   eviction correctness, leak-cycle baseline return.
7. Worldgen pacing only after seed-hash parity proof both seeds.
8. XP merging: entity-count reduction measured with exact conservation
   property tests incl. stacked counts and wall cases.
9. Settings UX: search/tabs/diff/undo everywhere, approval-gated design
   (Claude UI rejected; own plain smooth screen only).
10. Benchmark harness in-repo: repeatable scenes, world restore, 5-rep
    alignment; every superiority claim links its record.

Status: backlog only. Nothing here is implemented-and-measured today;
runtime/benchmarks NOT_RUN, M1 baselines BLOCKED.
