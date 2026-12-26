# VEXOR — Implementation Status

Updated 2026-12-25. Honest state only.

## Exists
- Repo created by Ajay: https://github.com/Pannu2009/Vexor (clean, separate; Majium private untouched, never rename)
- Benchmark & Regression Suite scaffold: `~/workspace/your_files/vexor-benchmark/` — 117 tests (114+3), all BLOCKED/NOT_RUN, 5-rep alignment, world restore, capture contract, e2e synthetic tests pass. No Minecraft capture harness, no real results, no perf claim.
- Architecture research: 12 lanes (core, renderer, culling, tick, memory, worldgen/lighting, batching, config/GUI, licensing, compat, benchmark gates, roadmap).
- Phase 0 docs: VEXOR-ROADMAP.md, VEXOR-ARCHITECTURE.md, FEATURE-PARITY.md, DEPENDENCY-AND-LICENSE-REGISTER.md, this file.

## Does not exist yet
No VEXOR code, no jar, no boot test, no benchmark run, no subsystem passing, no ATM10 Lite compatibility proven. Majium Build 42 (0.7.9-shahid) ATM Lite ~45 FPS with invisible chunks = INVALID baseline, not a VEXOR result.

## Phase 0 review checklist (ChatGPT lead, (Claude removed from active workflow), Ajay owner)
- [ ] VEXOR own licence: All Rights Reserved (owner-selected) (MIT/Apache vs LGPL vs ARR)
- [ ] Public-from-day-one confirm
- [ ] NeoForge floor pin vs ATM10 Lite shipped version
- [ ] FRAPI/Indium in v1? (default: no, no provides claim)
- [ ] Fusion minimum gate vs block
- [ ] Instant XP pickup default
- [ ] Shaders: none v1 confirm; server: client+integrated first confirm
- [ ] First milestone Proof of Hellfire scope/order approved
- [ ] Module structure + interfaces approved before code
- [ ] Benchmark capture harness owner/order (parallel track)

## Next step after review
Phase 0 implementation only: clean repo skeleton, licence/credits/provenance, CI verifyJar, config/flag/profiler shells, empty jar boots. No feature code until architecture approved. Implement incrementally per subsystem with spec→implement→review→test→compat→benchmark.

Phase 0 corrections done 2026-12-25 (12 lanes): clean-room operational, parity tiers, Renderer Stage1 plan, license comparison no decision, M0 plan only. Still no code/jar/boot/benchmark. Next: ChatGPT/Ajay approval + license: All Rights Reserved (owner-selected 2026-12-25) before M0 implementation.


## Superseded note (2026-12-25)
Phase-0 text above is historical. Current state: 0.4.1-rc2, see root IMPLEMENTATION-STATUS.md and docs/PARITY-MATRIX-M4.md. Runtime NOT_RUN, parity 0/18, M8 not approved, M9 forbidden.
