# VEXOR — Phase 0 Corrections Applied (2026-12-25 review)

12 lanes. Docs only, no code, no push, no license decision, M0 plan only pending approval.

1. Clean-room operational: `CLEAN-ROOM-OPERATIONAL.md` + `VEXOR-CLEAN-ROOM-EXPOSURE-REGISTRY.md` — per-feature S/I-nn/R/A, exposure, approved APIs, evidence, P-01..P-18, AI counts, Majhail exposed integrator-only, alternatives if separation impossible.
2. Parity tiers: `PARITY-TIERS.md` — Initial 6 / Deferred 6 / Experimental 5 / Excluded v1 1 (13b light replacement), full eventual parity, no silent drops, no parity claim with debt.
3. Renderer Stage 1: `RENDERER-STAGE1-PLAN.md` + 3 detail files — dirty tracking, scheduling, budgets/threading, fallback/recovery, correctness, performance. No mesher before gate.
4. License: `LICENSE-COMPARISON.md` — MIT/Apache/LGPL-3.0/ARR, no decision.
5. M0: `M0-CLEAN-BOOT-PLAN.md` — skeleton, registry/config/flags/logging/profiler/watchdog, CI verifyJar, runtime menu+world+server+removal, SHA. NeoForge corrected (not Fabric).

Contradictions resolved in new docs (supersede older wording where conflict): row13 split 13a/13b parity target unresolved; parity vs defaults defined; Saturn rows3/4/12; ecosystem exclusions; Build42 INVALID_BASELINE qualifier; S1/S2 acceptance split; renderer fail-open with loud log not crash; vanilla fallback mechanism; S1 budgets vanilla work, no VEXOR mesher thread; kill switch restart-only; ATM10 Lite naming; M0 requires license: All Rights Reserved (owner-selected 2026-12-25)/ARR notice+credits/provenance, skeleton not empty jar, dedicated-server smoke, Ajay boots exact SHA; MIT reuse exception reclassified adapted; spec source-reading limits; own license does not authorize copying.
Remaining blockers: Ajay license: All Rights Reserved (owner-selected 2026-12-25), public confirm, NeoForge pin, FRAPI/Fusion/XP/shaders/server decisions, architecture approval before M0 code, benchmark capture harness.
