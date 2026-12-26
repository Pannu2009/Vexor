# VEXOR Defect Register (audit corrections 0.4.1-rc2; Agent-2 P1 pass 0.4.2-rc3)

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

## Agent-2 independent review P1 pass (0.4.2-rc3)

Source: Agent-2 review of frozen rc2 snapshot. "Fixed" = code changed +
unit test where pure logic; runtime NOT_RUN for all.

| ID | Sev | Defect | Fix | Tests |
|---|---|---|---|---|
| R2-01 (P1-1) | P1 | Adaptive engine ignored safe mode/kill/compat gates; disabled module mutated+persisted config via tab and command | Gate enforced in AdaptiveEngine itself: analyse read-only+labelled, stage/confirm/undo refuse; diagnostics shows adaptive gate | P1Fix wiringChecks; owner-boot safe-mode check |
| R2-02 (P1-2) | P1 | Balanced staged literal Balanced values; recommendation display-only | Balanced resolves to analysis recommendation; diff names effective values ("Balanced (adaptive: Fastest values)") | P1Fix balancedResolvesToRecommendation |
| R2-03 (P1-3) | P1 | Confirm recomputed diff vs current config, overwriting manual changes; staged preset never expired; undo clobbered post-apply manual changes | Staged diff bound to before-snapshot+target+fields+time; confirm applies exactly that diff, refuses on expiry (120s) or changed settings; re-analyse/screen-close cancels; undo restricted to applied fields, skips manually-changed fields | P1Fix stagedExpiryAndUndoPlan |
| R2-04 (P1-4) | P1 | persistField swallowed write failures and UI claimed "saved"; debouncer dropped failed fields | persistField true only if spec loaded + set ok + read-back matches; failures queued in pendingPersistFields + retried (screen tick, diagnostics); debouncer due/remove/markFailed keeps failed fields dirty; all status text conditional on verified save | P1Fix debouncerRetryAfterFailure + wiringChecks |
| R2-05 (P1-5) | P1 | XP scan bound counted examined only; skip+wrap iteration O(level size); all dimensions scanned same tick | Cursor scan: at most 8192 entities iterated per pass in total incl. wrap, no skip loop; per-dimension tick phase desync; merged-orb/member revalidation after spawn | P1Fix xpScanCursorTrueBoundAndRotation |
| R2-06 (P1-6) | P1 | Mixin diagnostics synchronized hash-set on every hot-path call forever, incl. safe mode; culling gate after exemption/registry work | Per-handler plain-boolean fast path (no sync/hash/log after first call); ClientCulling gates before exemption/camera/registry; whitelist lookup skipped when empty | P1Fix wiringChecks (per-mixin fast path) |
| R2-07 (P1-7) | P1 | "48 per frame" occlusion budget was per 8ms window; voxel probes unbounded (~47k/window worst); occlusion at any range | Relabelled per-8ms-window everywhere; hard voxel-probe budget 8192/window fail-open; occlusion range capped 128 blocks; cache negative-age guard fixed | P1Fix occlusionVoxelBudgetFailsOpen + window index |
| R2-08 (P1-8) | P1 | CI fetched tarball by ref name; verify-jar.txt had no commit/run binding | Tarball fetched by exact github.sha; VEXOR_COMMIT/run id/attempt stamped into verify-jar.txt (SHA format asserted); artifact named by SHA; verifyJar also binds mixins.json list + VexorMod.VERSION | P1Fix wiringChecks; CI artifact inspection |
| R2-09 (P1-9) | P1 | Provenance register M0-only; T3 filename-inventory exposure ungraded; no Section 7.4 option per feature | Per-subsystem register completed; exposure graded T3 per feature; eligibility honestly recorded as NOT established, no 7.4 option fabricated; clean-room claim softened in README/PROVENANCE/mods.toml. **Process item remains OPEN** until lead+owner record a 7.4 ruling per feature | P1Fix wiringChecks (T3/7.4 present); doc review |

Open: D-01 (renderer), D-14, D-15, R2-09 (eligibility ruling pending
lead+owner; register/claim fixes done). Everything else fixed in code,
runtime NOT_RUN. M8 not approved, M9 forbidden.

## Swarm integration wave 1 (0.4.3-rc4, historical; current 0.5.1-rc6)

| ID | Sev | Defect | State |
|---|---|---|---|
| S-01 | P1 | 21/25 swarm sections provenance-ineligible (provisional/weaker/hold) | Isolated, not integrated; 7.4 rulings owed |
| S-02 | P1 | Section 06 entitytick QA P1 (lcm AI-period) | Open in swarm tree; section isolated, default OFF there |
| S-03 | P1 | Section 14 lightqueue producer-hook P1 | Open; section isolated, client-only design |
| S-04 | P2 | Section 17 has no QA gate; dependency data not read by adapter | Scan read-only, labelled; QA owed |
| S-05 | P2 | Sections 12/22 dormant (no producer/draw hook) | No toggle exposed; not parity |
| S-06 | P2 | Immersive render frame-skip may flicker at band edges | Opt-in OFF, passive animals only, playtest owed |

## RC3 independent review (R3) dispositions, 0.4.3-rc4

| ID | Sev | Defect | State |
|---|---|---|---|
| R3-01 | P0 | XP scan wrap re-matched orbs, duplication by default, lone orb self-group | FIXED in code: cursor never wraps in a window; identity dedupe in scan + distinct-member guard in mergeGroup; regression tests (smaller-than-budget, lone orb, uniqueness, conservation). Runtime NOT_RUN |
| R3-02 | P1 | Config set() without save(), "(live, saved)" not a disk claim | FIXED in code: spec.save() in write(), throw = failure + retry queue; tripwire test. Kill-process disk check on owner checklist |
| R3-03 | P1 | Provenance eligibility unruled; stray clean-room wordings | Wordings removed; eligibility still OPEN, hold sections not integrated |
| R3-04 | P2 | Scan cursor iterator retained, WeakHashMap leak | Cursor dropped on level unload; iterator still retained between passes while level loaded (bounded, dedupe guard) |
| R3-05 | P2 | Undo consumed on failed persist / all skipped | FIXED: undo record kept in both cases |
| R3-06 | P2 | Reload clobbers debounce-dirty fields; retry owner after close | Dirty fields preserved across refresh; retry still screen/diagnostics driven |
| R3-07 | P2 | BE registry lookup per frame, boxed keys | BE id cached per type; boxed keys remain, unmeasured |
| R3-08 | P2 | BadOptimizations gating narrower than reason | FIXED: gates small-skips + popups-weather + particle-cap |
| R3-09 | P2 | Whitelist scope wording/validation | Label narrowed to distance-only; truncation/validation remain |
| R3-10 | P2 | Particle cap effective 90% of label | Label now states 90% headroom + window-edge burst |
| R3-11..14 | P2/P3 | Diagnostics residuals, culling residuals, dead logic, verifyJar residuals | Recorded, not fixed this wave; parity labels honest |
