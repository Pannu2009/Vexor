# VEXOR swarm integration — wave 1 (0.4.3-rc4, historical; current 0.5.1-rc6)

Runtime: **NOT_RUN**. Parity accepted: **0/18**. M8: not approved. M9: not
authorized. No FPS/superiority claim. No clean-room claim.

## Provenance gate (hard)

Source: `~/workspace/vexor-swarm/00-integration/PROVENANCE.md`. Only
sections ruled **Eligible (declared)** were integrated. Provisional (E1),
weaker-evidence (E2) and hold (undeclared exposure) sections were NOT
integrated; they stay isolated in the swarm tree pending recorded
Section 7.4 rulings by lead + owner. Rewriting in own words does not
make copied code independent; no Majium/upstream code, constants,
structure or assets were copied by this wave.

| Section | Ruling | This wave |
|---|---|---|
| 12 worldgen queue | Eligible (declared) | Integrated, dormant adapter |
| 17 adaptive modpack scan | Eligible (declared) | Integrated, wired into AdaptiveEngine |
| 22 render batching | Eligible (declared) | Integrated, dormant adapter |
| 23 immersive scaling | Eligible (declared) | Integrated, Phase A render-only, opt-in OFF |
| 04,05,07,10,11,21 | Provisional | Isolated — listing scope unrecorded |
| 01,02,03,20 | Weaker-evidence only | Isolated — needs recorded 7.4 choice |
| 06,08,09,13,14,15,16,18,19,24,25 | Hold | Isolated — exposure undeclared |

Consequences, honestly: renderer scheduler (01), settings UI logic
(18), adaptive hardware (16), entity tick (06, QA P1 lcm AI-period
open) and light queue (14, producer-hook P1 open) are **not** in this
build. Renderer replacement is still missing; light-engine replacement
remains excluded in v1. Existing rc3 adaptive/settings code is
unchanged in behaviour except the section-17 scan enrichment and the
new immersive toggle.

## What is wired

- **17 adaptive-mods**: `AdaptiveEngine.analyse()` builds `ModInfo`
  from the loader mod list (id, display name, keyword category),
  runs `ModpackScanner`, and shows pack grade, aggregate score, heavy
  count, top-5 rated mods with advice, and scan warnings in the
  Adaptive tab / `/vexor adaptive` summary. Dependency data is not
  read yet, so advice capping is by category only (labelled in UI).
  Preset flow unchanged: Balanced/Fastest/Best Video, confirm diff,
  per-field persistence, undo. Gameplay throttles are never set by
  presets; the immersive toggle is not a preset field.
- **23 immersive**: client config `immersive.immersive_render_scaling`
  default **false**, settings toggle on the Culling tab, module
  `immersive-render` (safe-mode/early-kill gated). When on, far
  passive animals (not babies, not named/leashed/ridden/glowing,
  not targeted/recently hurt) are drawn on fewer frames per the
  policy band. Render only; ticking untouched. No server tick scaling
  (Phase B/C not approved).
- **12 worldgen queue**: module `worldgen-queue`; queue drained per
  server tick, dimension cancelled on level unload, cleared on server
  stop. **No producer hook and no toggle** — nothing offers work, so
  no behaviour changes. Not parity (row 7 stays NOT_IMPLEMENTED).
- **22 batching**: module `batching`; planner + state tracker with
  tracker invalidation on level unload. **No draw-collection hook and
  no toggle** — no renderer pass calls it. Not parity (row 6 stays
  NOT_IMPLEMENTED).

## Known issues / next

- P1: provenance rulings for 21 isolated sections (R2-09 class).
- P1: renderer replacement missing (row 1); scheduler 01 isolated.
- P1: section 06 lcm AI-period QA P1 and section 14 producer-hook P1
  remain open in the swarm tree; both sections isolated.
- P1: runtime/benchmark evidence absent; M1 baselines BLOCKED.
- QA for 17 (no QA.md gate in swarm) still owed; scan is read-only.
- Ajay approves final settings UI look; no UI redesign in this wave.
