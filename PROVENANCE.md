# PROVENANCE

Date: 2026-12-26. Spec source: user's behaviour spec + docs/ARCHITECTURE.md
(written from that spec before code). Reference consulted for code, names,
layout, constants, or strings: none. Only `docs/OLD-NAME-LIST.txt` (old type
identifiers) for collision checking. Credits: no third-party code/text used;
none stripped. Published textbook methods credited in code where used
(Gribb–Hartmann frustum extraction; radix sort; buddy allocation).
Similarity is not legal clearance. No licence-clear claim is made.

Integration audit (coordinator, 2026-12-26): 85 new type names, **zero**
collisions with OLD-NAME-LIST.txt. Zero `majium`/`sodium`/`jellysquid`/
`fabric`/`frapi` strings in `src/`. Zero stubs/UOE/TODO in code. Pure-Java
tree (all but 4 Minecraft-GUI files) compiles on Temurin JDK 21; all 8 test
harnesses pass. Runtime in Minecraft: NOT_RUN.

| Part | Files (main/test) | Lines main | Spec | Uncertain areas | Verdict |
|---|---|---|---|---|---|
| core+sight | 8/1 | 559 | spec §3,9 | portal masks computed in bake (not yet) | original |
| vault | 5/1 | 568 | spec §2 | none identified | original |
| bake | 9/1 | 611 | spec §1 | snapshot impl is platform's | original |
| draw | 7/1 +2 shaders | 771 | spec §4,9 | no LWJGL bridge impl; shaders unwired | original |
| blend | 4/1 | 324 | spec §5 | intersecting-quad limit (documented) | original |
| screen | 10/2 | 1043 | spec §6 | GUI MC API signatures compile-unverified | original; GUI fit derivative-uncertain* |
| model | 9/1 | 841 | spec §7 | no MC-facing adapter yet | original |
| platform/build | 0 | 0 | spec §8 | part did not complete | **missing** |

*Screen verdict note: code written from spec with own names/layout; the
uncertainty is unverified Minecraft API fit, not copied content. Marked
derivative-uncertain in the table sense requested, pending compile against
real 1.21.1 mappings.

Renames from collision checks: `Preset`→`QualityPreset` (screen; core used
QualityPreset from the start), nested `Builder`→`DraftBuilder` (model).
Duplicate simple name across packages: `MeshPayload` exists in both `bake`
(opaque bytes+quad count) and `vault` (stored payload) — different packages,
compiles fine, flagged here for a future rename decision.

## Host layer (2026-12-26, coordinator integration)
Host packages under client/render/host/{snapshot,mesher,fluid,portal,gl,settings,lifecycle}
(23 main files) + platform adapter src/platform/.../host/{mc,gl/lwjgl} (5 files,
compile-unverified). Own-written from behaviour spec; Majium/Sodium code, names,
constants and structure not copied; credits/licences untouched, no credit removal.
Collision check: host types 1/40 vs OLD-NAME-LIST (nested Builder, renamed
SectionBuilder at integration); type overlap vs Majium 3.5% generic nested only;
token similarity host median 0.217, max 0.318, 0 files >=0.5. Similarity is not
legal clearance. Sodium PolyForm Shield blocker still standing until a shipped
replacement is verified in game. Runtime NOT_RUN.
Copilot GL zip (_91) audited before integration: DrawBatch origin fix, pure GL
helpers and LwjglTerrainBridge (relocated to platform root, state-restore fixes
applied) integrated; TerrainDrawLoop/GlFailureGate present but INACTIVE —
active sequencer is SectionDrawPlanner+DrawExecutor, active gate is
lifecycle.FailOpenGuard. One path only when wired.
