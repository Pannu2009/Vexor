# VEXOR Defect Register (audit corrections, 0.4.1-rc2)

Severity: P1 blocks RC acceptance, P2 correctness/UX, P3 minor.
"Fixed" = code changed + unit test where pure logic; runtime NOT_RUN for
all until owner boots the exact CI jar.

| ID | Sev | Defect | Root cause | Fix | Tests |
|---|---|---|---|---|---|
| D-01 | P1 | Renderer replacement missing while metadata said "VEXOR replaces Sodium" | Claim ahead of implementation | Honest wording everywhere: no renderer replacement yet, incompatible ≠ provides | verifyJar block parse; compat test |
| D-02 | P1 | verifyJar substring checks could false-positive on legitimate reason text / miss real provides | Whole-file `contains` checks | Parse dependency blocks; provides-key regex; incompatible set == CompatLogic HARD; version from project.version | AuditCorrection compat agreement; CI verifyJar |
| D-03 | P1 | CompatLogic vs neoforge.mods.toml disagreed (entityculling overlap but loader-blocked; 6 HARD ids undeclared; overlap gating unwired dead code) | Two sources of truth, no enforcement | CompatLogic single source; toml mirrors HARD only; boot adapter gates overlap modules; verifyJar+tests enforce | AuditCorrection compatTomlAgrees |
| D-04 | P2 | XP merge masked invalid count with Math.max(1,count), inventing/destroying XP; no revalidation; centroid could be inside wall; scan examined unbounded entities and starved past cap | Adapter shortcuts | totalValue rejects value/count<=0/overflow/over-cap; member revalidation; destination full-block + LOS check; merged count verified before discard; bounded rotating scan (8192 examined/512 orbs) | AuditCorrection xp tests |
| D-05 | P2 | Occlusion budget starved entities past first 48/window forever; per-check double[7][3] + lambda allocations | First-come budget, allocating samples | OcclusionBudget rotating slot priority + reserve; flat reusable sample buffer; singleton probe; whitelist parsed-id set | AuditCorrection budget/flat tests |
| D-06 | P2 | Config persist wholesale on every slider tick | persist() wrote all fields | persistField per-field only (wholesale removed); slider debounce 400ms; flush on close; reset writes shown fields only | AuditCorrection debounce test |
| D-07 | P2 | Safe-mode registry reported particle-cap READY; one generic disabled reason | Safe list incomplete, reason not plumbed | Safe mode disables all non-core incl. particle-cap+adaptive; per-module reasons (safe mode/early kill/compat/wrong side) | AuditCorrection registry reasons |
| D-08 | P2 | Culling exemptions incomplete (items/orbs/falling blocks/clouds/lightning/display/marker/interaction/leashed/vehicle/controlling; BE spawner) | Short exemption list | Expanded entity + BE exemption lists, fail-open | Code inspection; runtime NOT_RUN |
| D-09 | P2 | Fail-soft mixins silent when skipped (defaultRequire 0) | No application reporting | MixinDiagnostics log-once per handler + summary at construction/client setup + /vexor diagnostics (observed vs not-yet-observed) | AuditCorrection mixin diagnostics |
| D-10 | P2 | Worldgen "bounded queue / never deeper" contradicted urgent/progress/vanilla-pace admissions | Docs claimed total bound code never enforced | Code+docs agree: deferrable admission bound only; urgent/progress/vanilla may exceed; explain() says so | AuditCorrection worldgen bound |
| D-11 | P1 | Adaptive/preset logic dead classes, no adapter/UI/undo | Logic built without wiring | AdaptiveEngine wired: hardware (cores/heap/RAM, VRAM unknown), ModList per-mod heuristic evaluation, Fastest/Balanced/Best Video, diff+confirm, per-field apply, undo + persisted undo file; Adaptive settings tab + /vexor adaptive commands | AuditCorrection adaptive tests |
| D-12 | P2 | Parity matrix 14 grouped rows, disconnected logic implied implemented | Matrix drift | Exactly 18 rows; disconnected = NOT_IMPLEMENTED; renderer MISSING, light EXCLUDED; 0/18 accepted | Doc review |
| D-13 | P3 | Settings screen docs claimed session-only/not reachable after persist+registration landed | Stale comments | Docs/status text corrected to per-field saved | Doc review |
| D-14 | P1 | Sign-text culling + debug-renderer skip missing | No safe API found yet | Still open, recorded NOT_DONE (rows 5/15) | — |
| D-15 | P1 | Runtime/benchmark/compat evidence absent; M1 baselines BLOCKED | No owner boot/benchmark yet | Still open; NOT_RUN labels kept; M8 not approved, M9 forbidden | — |

Open: D-01 (renderer), D-14, D-15. Everything else fixed in code,
runtime NOT_RUN.
