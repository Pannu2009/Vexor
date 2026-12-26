# VEXOR Parity Matrix — 18 rows (audit-corrected rc2; Agent-2 P1 pass 0.4.2-rc3)

Honest state only. **Parity accepted: 0/18.** Runtime for every row:
**NOT_RUN** (no owner boot of this build; M1 baselines BLOCKED/NOT_RUN).
Disconnected pure logic = **NOT implemented**, however complete the logic
class looks. No FPS, superiority, or compatibility claim is made for any
row. Behaviour descriptions were checked against the owner-provided
Majium Build 42 reference inventory (feature areas only; see
PROVENANCE.md — no code/structure/constants/assets copied).

States: IMPLEMENTED_UNTESTED = wired adapter + config in jar, runtime
NOT_RUN. PARTIAL = part wired, part missing/disconnected.
NOT_IMPLEMENTED = pure logic only or nothing. MISSING / EXCLUDED as marked.

| # | Area (Majium 42 behaviour) | Implementation state | Production adapter + config | Correctness tests | Runtime | Limitations | Acceptance evidence |
|---|---|---|---|---|---|---|---|
| 1 | Sodium renderer replacement (chunk renderer, shaders/models) | MISSING — no renderer replacement | None; Stage-1 plan docs only | None | NOT_RUN | Sodium declared incompatible without replacement; shaders unsupported | None — not accepted |
| 2 | Lithium tick optimizations | NOT_IMPLEMENTED (pure TickSkip/AiCache logic, disconnected) | No adapter, no config | M4LogicTest tick default-off only | NOT_RUN | No tick path touched | None — not accepted |
| 3 | FerriteCore memory reduction | NOT_IMPLEMENTED (pure MemoryDedup logic) | No adapter, no config | M4LogicTest dedup identity | NOT_RUN | No retained-memory change | None — not accepted |
| 4 | ModernFix startup/memory | NOT_IMPLEMENTED (pure Startup logic) | No adapter, no config | None wired | NOT_RUN | Startup unchanged | None — not accepted |
| 5 | MoreCulling (leaf/sign/frame/back culling) | PARTIAL | Painting/item-frame back culling wired (`hide_backs_of_paintings_and_item_frames`); leaf/sign-text culling missing | M2M3 facing-away test | NOT_RUN | Sign text NOT_DONE; no leaf culling | None — not accepted |
| 6 | ImmediatelyFast batching | NOT_IMPLEMENTED (pure Batching logic) | No adapter, no config | None wired | NOT_RUN | HUD/text/item batching absent | None — not accepted |
| 7 | Noisium worldgen | NOT_IMPLEMENTED (pure Worldgen pacing logic, default off, seed parity unproven) | No adapter, no config | AuditCorrectionTest worldgen bound | NOT_RUN | Worldgen untouched; deferrable bound only, urgent/progress may exceed | None — not accepted |
| 8 | Clumps XP orb merging | IMPLEMENTED_UNTESTED | Server LevelTick adapter; `merge_xp_orbs`, radius, max value (COMMON) | M2M3 total/cap; AuditCorrection invalid count/overflow; P1Fix cursor bound/rotation | NOT_RUN | Fresh merged orb (age/motion reset); cursor scan iterates at most 8192 entities/pass in total (wrap included), dimensions desynced | None — not accepted |
| 9 | Immersive Optimization (far-mob slowdown) | NOT_IMPLEMENTED | No adapter, no config | None | NOT_RUN | Gameplay-affecting parts not built | None — not accepted |
| 10 | FastSuite recipes | NOT_IMPLEMENTED (pure RecipeCache logic) | No adapter, no config | M4LogicTest cache generation | NOT_RUN | Recipe path untouched | None — not accepted |
| 11 | AI Improvements | NOT_IMPLEMENTED (pure AiCache logic) | No adapter, no config | None wired | NOT_RUN | AI/pathfinding untouched | None — not accepted |
| 12 | AllTheLeaks leak guard | NOT_IMPLEMENTED (pure LeakGuard logic) | No adapter, no config | None wired | NOT_RUN | No leak detection in production | None — not accepted |
| 13 | ScalableLux light engine | EXCLUDED v1 (pure LightQueue scheduling logic only, disconnected) | No adapter, no config | None wired | NOT_RUN | Light engine replacement excluded v1 by decision | None — not accepted |
| 14 | EntityCulling (entity/BE behind walls) | PARTIAL (entity occlusion wired; BE behind-wall not done) | EntityRenderDispatcher mixin; `hide_entities_behind_walls`; rotating probe budget per 8ms window (48 checks + 8192 voxel probes max/window, not per frame), 128-block range cap, fail-open | M2M3 occlusion; AuditCorrection budget/flat samples; P1Fix voxel budget | NOT_RUN | Sample-ray approximation; BE occlusion absent; exemptions list in ClientCulling | None — not accepted |
| 15 | BadOptimizations small skips | PARTIAL | Empty-particle, FOV-when-off, tutorial skips wired + config; debug-renderer skip missing | M2M3 skip predicates | NOT_RUN | Debug skip NOT_DONE | None — not accepted |
| 16 | Sodium Extra visual toggles + own settings UI | PARTIAL | Toast hide, rain/snow toggle, particle cap, settings screen + Adaptive tab wired; fog/animation logic disconnected | M4 particle cap; AuditCorrection debounce/adaptive | NOT_RUN | Fog/animation toggles absent; UI approval pending owner | None — not accepted |
| 17 | Ksyxis spawn-chunk policy | NOT_IMPLEMENTED (pure SpawnChunk logic, default off) | No adapter, no config | M4LogicTest spawn default-off | NOT_RUN | Spawn chunks vanilla | None — not accepted |
| 18 | Chloride distance culling tiers | PARTIAL (single distance + hysteresis, no tiers) | Entity/BE distance culling wired; draw-distance config + whitelist | M2M3 hysteresis | NOT_RUN | No distance tiers; render-only | None — not accepted |

Plus VEXOR-own (not parity rows): adaptive engine (wired rc2, P1-fixed
rc3: hardware/modpack analysis, Balanced applies the recommendation,
exact staged diff with 120s expiry, gate-enforced in engine, undo
restricted to applied fields, VEXOR config only, honest persist/retry),
compat gating, safe mode, mixin diagnostics (cost-once fast path),
`/vexor diagnostics|adaptive` commands. All runtime NOT_RUN.
Provenance eligibility: T3 exposure graded per feature, Section 7.4
ruling pending — see PROVENANCE.md (R2-09 open).
