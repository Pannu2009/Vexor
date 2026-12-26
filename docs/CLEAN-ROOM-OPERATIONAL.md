# VEXOR — Clean-Room Operational Process (Phase 0 correction)

Status: process defined, no feature assigned yet, no code. Detail: `VEXOR-CLEAN-ROOM-EXPOSURE-REGISTRY.md`.

## Roles
- **S spec author:** ChatGPT lead. Observable behaviour, constraints, acceptance tests only. No code/structure/names/constants/comments/close paraphrase.
- **I-nn implementer:** fresh isolated session per feature, receives only frozen spec + approved API/docs packet.
- **R reviewer:** (Claude removed from active workflow). Reviews vs spec; if R opens reference/Majium source for a feature, R cannot implement/repair it.
- **A owner/tester:** Ajay, black-box acceptance, scope/license exceptions. Approval cannot un-taint.
- **Main Majhail:** integrator/build/GitHub/test execution only. Context contains Majium history = exposed for every parity feature unless register proves otherwise. Must not author/edit feature logic; defects go to I-nn or new clean implementer via black-box report.

AI agents count as implementers. Identity = session + loaded context, not model name. Summaries/memory/subagent returns carry taint. Fresh session qualifies only with demonstrable isolation: no Majium/reference material in prompt/files, no need to open them, input manifest recorded before work. Accidental exposure: stop, quarantine branch, new implementer restarts from frozen spec. Waiting/renaming/rewording does not remove human exposure.

For Sodium current (PolyForm Shield), GPL, protective/ARR/unresolved: spec side uses public docs + black-box behaviour only; no source reading by anyone assigned to that feature.

## Workflow
1. Record existing exposure (registry seeding, UNKNOWN = tainted).
2. S freezes spec + acceptance tests, hash recorded.
3. Sanitised packet: spec + approved APIs/docs only.
4. Assign I-nn, record context/input manifest + no-exposure attestation.
5. I-nn implements without reference/Majium access.
6. R spec-leakage + diff review, A black-box test.
7. Provenance entry before merge. No entry = no merge.

Provenance `P-nn`: feature, spec version/hash, spec/implementation/reviewer/tester identities, references+versions+licenses+dates consulted by spec/review side, implementer attestation + input manifest, third-party code/assets (expected none), tests/benchmarks/limitations, incidents/restarts/exceptions.

## Per-feature assignments (18)
Implementers I-01..I-18 are placeholders for fresh isolated sessions, not yet assigned. Spec author S for all; reviewer R; tester A.

| # | Feature | Impl | Exposure rule | Approved APIs/docs | Evidence | Prov |
|---|---|---|---|---|---|---|
|1|Renderer|S1 scheduling first|No current Sodium source; PolyForm risk|Vanilla rendering/buffers, NeoForge client events, OpenGL docs|Golden scenes, ATM10 Lite zero invisible, p95/p99|P-01|
|2|Tick|Lithium LGPL behaviour only|Vanilla tick, NeoForge tick events|Identical outcomes/state hashes, MSPT|P-02|
|3|Memory|FerriteCore MIT, prefer rebuild|Vanilla model/blockstate, Java memory|Retained memory, eviction, leak baseline|P-03|
|4|Startup|ModernFix LGPL behaviour|NeoForge/FML lifecycle, reload APIs|Startup time, lazy traces, reload|P-04|
|5|Face culling|MoreCulling GPL+author restriction|Vanilla face culling|Zero false culls leaf/sign/frame/glass/fluid|P-05|
|6|Batching|ImmediatelyFast LGPL behaviour|Vanilla GUI/font/item/buffer|Pixel-identical, ordering, reload|P-06|
|7|Worldgen|Noisium LGPL behaviour|Vanilla generator/noise/random|Seed hashes identical, allocation|P-07|
|8|XP merge|Clumps MIT, prefer rebuild|Vanilla XP orb/player, NeoForge events|XP conserved, cap, Mending|P-08|
|9|Far entity|Immersive GPL behaviour|Vanilla entity/goal/tick|Opt-in only, equivalence, tick|P-09|
|10|Recipes|FastSuite MIT, prefer rebuild|Vanilla recipe manager, reload listeners|Exact outputs, priority, invalidation|P-10|
|11|AI/path|AI Improvements unresolved=ARR, docs only|Vanilla navigation/goal/brain|Paths complete, invalidation, no frozen AI|P-11|
|12|Leak guards|AllTheLeaks MIT, prefer rebuild|Java weak refs, NeoForge lifecycle|Load/unload baseline, no retained worlds|P-12|
|13|Lighting|ScalableLux LGPL; no replacement v1|Vanilla light/ticket, chunk events|Zero dark, light equivalence, counters|P-13|
|14|Occlusion|EntityCulling protective, docs only|Vanilla renderers/frustum/raycast|Fail-open, exemptions, zero false culls|P-14|
|15|Small skips|BadOptimizations license conflict, docs only|Vanilla particle/toast/tutorial/GUI/FOV|Skip counters, visual equivalence|P-15|
|16|Visual toggles|Sodium Extra LGPL, own UI|NeoForge config/screen, vanilla weather/toast|Vanilla defaults, toggle screenshots, migration|P-16|
|17|Spawn chunks|Ksyxis MIT, prefer rebuild|Vanilla chunk source/ticket, forced chunks|Ticket policy, forceload wins, warning|P-17|
|18|Distance tiers|Chloride bundling forbidden, docs only|Vanilla entity render distance|Tiers+hysteresis, render-only, zero false|P-18|

## If separation impossible — stop, do not claim clean-room
Alternatives in order: delay feature; restart new implementer/quarantine; MIT rows 3/8/10/12/17 only as explicitly recorded licensed adaptations with notices + Ajay approval (not clean-room; row15 only after license resolved); written permission; unmodified external dependency where license+compat allow (no parity claim as own); re-scope/drop by recorded Ajay+ChatGPT decision; renderer pivot to companion optimizer beside Sodium.
Hybrid fallback: original VEXOR layer + declared upstream dependencies (companion), MIT adaptations with notices, permission asks in parallel, tainted rows delayed/dropped with gap stated. Licence-compliant adaptation of everything in one jar is impossible with Sodium-current + ARR code inside. Credit is not permission. Renaming/AI paraphrase/private-then-public fixes nothing.
