# VEXOR — Feature Parity (18)

Full Majium parity, no intentionally reduced set. Parity = observable behaviour/function, independently implemented, not copied code/structure/names. Status all NOT_STARTED/NOT_RUN until built+measured. Saturn: upstream gone, covered by memory/startup/leak work, standalone declared incompatible — not a 19th row.

| # | Majium feature area | VEXOR subsystem | Phase | Default | Acceptance |
|---|---|---|---|---|---|
|1|Sodium renderer|render S1→S2|5–6|On, kill switch|ATM Lite correct, golden scenes, p95/p99 gain/parity|
|2|Lithium tick|tick|4|On|Tick outcomes identical, MSPT gain|
|3|FerriteCore memory|memory|4|On|Retained/RAM down, forced-eviction correct|
|4|ModernFix startup|memory/startup|4|On|Startup overhead ≤3%/500ms, lazy loads|
|5|MoreCulling|culling|3|On|Zero false culls, leaf/sign/frame scenes|
|6|ImmediatelyFast|batching|6|Experimental→On|Pixel-identical HUD/text/items|
|7|Noisium worldgen|world|4|Off until parity|Seed hash identical both seeds|
|8|Clumps XP|tick|2|On server|Merge cap, Mending correct|
|9|Immersive Optimization|tick/culling|4|Gameplay parts Off|Far-mob slowdown opt-in only|
|10|FastSuite recipes|tick|4|On|Exact outputs, reload invalidation|
|11|AI Improvements|tick|4|Cache On, rest Off|Paths complete, no frozen AI|
|12|AllTheLeaks|memory|4|On|Leak cycles baseline, no retained worlds|
|13|ScalableLux light|world|9 gate|Off|No replacement v1; counters/scheduling first, dark-chunk zero|
|14|EntityCulling equiv.|culling|3|On|Fail-open ray, exemptions, TTL|
|15|BadOptimizations equiv.|batching/skips|2|On|Empty particle/toast/tutorial/FOV/debug skips|
|16|Sodium Extra equiv.|batching/skips+config|2|Vanilla defaults|Toast/weather/animation toggles own UI|
|17|Ksyxis equiv.|world spawn|4|Off, restart|Ticket policy, forceload wins, farms warned|
|18|Chloride equiv.|culling distance|3|On|Distance tiers+hysteresis, render-only|

Plus VEXOR own: presets, FPS Box, watchdog/fail-safe, compat gating, benchmark diagnostics, safe mode.
Parity check is black-box observable behaviour vs Majium Build 42; missing feature removing workload = workload mismatch, not optimization. Any row re-scoped needs Ajay+ChatGPT explicit decision recorded here.

Tiers: see PARITY-TIERS.md (Initial 6/Deferred 6/Experimental 5/Excluded v1 1). Row13 split 13a scheduling not parity / 13b replacement unresolved.

## Status 0.5.1-rc6

Accepted: **0/18**. Rows 6 (batching) and 7 (worldgen): dormant
logic integrated, no producer/draw hook = **NOT_IMPLEMENTED**
(batching explicitly DISCONNECTED in rc6). Row 9 (immersive):
Phase A render-only opt-in integrated, tick scaling absent =
**PARTIAL, not accepted**. Row 1 renderer replacement **MISSING**;
rc6 adds a dirty-section intercept + priority re-issue scheduler over
vanilla meshing (docs/RENDERER-RC6.md), which is not a renderer
replacement and accepts no parity row. Row 13 light replacement
**EXCLUDED v1**. Disconnected logic never counts as implemented.
Runtime NOT_RUN.
