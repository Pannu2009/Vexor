# VEXOR — Feature-Parity Tiers (Phase 0 correction)

Sequencing, not scope reduction. Full eventual parity = all 18. Deferred/Experimental/Excluded rows are parity debt, stay in ledger with phase+gate, block "full parity/stable replacement" claims. Re-scope needs recorded Ajay+ChatGPT decision. Parity = capability exists + passes acceptance when enabled; safety/gameplay defaults may differ. Current state all rows NOT_STARTED/NOT_RUN. Parity scope = 18 areas only; shaders/Iris, FRAPI/Indium provides, dedicated-server parity are explicit non-parity exclusions until Phase 9. Saturn outcomes accepted under rows 3/4/12, no 19th row; standalone Saturn declared incompatible.

Count: Initial 6, Deferred 6, Experimental 5, Excluded v1 1.

## Initial v1 (fail-open, visually vanilla at defaults, zero false culls, measurable gain or default off)
5 MoreCulling equiv, 8 Clumps XP (cap, Mending, XP conserved), 14 EntityCulling equiv (fail-open, exemptions), 15 BadOptimizations equiv (empty skips, no visible change), 16 Sodium Extra equiv (own UI, vanilla defaults), 18 Chloride equiv (tiers+hysteresis, render-only).

## Deferred v1.x parity train (needs baseline + correctness oracles; workload without feature = mismatch, not win)
1 Sodium renderer (S1→S2, ATM10 Lite correct, golden match, p95/p99, kill switch, per-section fallback), 2 Lithium tick (identical outcomes, MSPT), 3 FerriteCore memory (retained down, eviction), 4 ModernFix startup (≤3%/500ms overhead, pack-safe lazy), 10 FastSuite recipes (exact outputs, atomic invalidation), 12 AllTheLeaks (cycles to baseline).

## Experimental v1 opt-in only, default off risky parts, never presets, no parity credit while default-off
6 ImmediatelyFast (pixel-identical gate), 7 Noisium (seed hash identical both seeds), 9 Immersive (gameplay throttle permanently opt-in unless re-scoped), 11 AI Improvements (cache may graduate, rest off, no frozen AI), 17 Ksyxis (ticket policy, forceload wins, farm warning, restart label).

## Excluded v1 (still owed)
13 ScalableLux light-engine replacement: v1 vanilla propagation + scheduling/coalescing/counters only, no parity credit. Split 13a scheduling (not parity) / 13b replacement (Phase 9 gate, Ajay+ChatGPT approval, then Deferred→Experimental, zero dark chunks + identical light before default-on). Row 13b unresolved means "full parity target", not full parity.

Promotion: Excluded→Deferred→Experimental→Initial; correctness oracle before perf claim; 5-rep benchmark vs vanilla + Majium Build 42 valid scenes only (Build 42 ATM10 Lite invisible chunks = INVALID_BASELINE). VEXOR own presets/FPS Box/watchdog never substitute missing row.
