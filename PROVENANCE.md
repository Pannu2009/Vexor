# Provenance and clean-room rules

This file records where VEXOR's code comes from and the rules that keep it
that way. It is part of the project's first-commit foundation and is updated
in the same commit as any change it describes.

## Origin

VEXOR is an independent, clean-room implementation written for this
repository. Its architecture is designed from first principles, from the
public Minecraft/NeoForge APIs, and from measured behaviour of the game —
not by porting, translating, or re-creating another mod's implementation.

## Majium separation

- Majium is a **separate, private** project. It stays private.
- Majium is **not renamed** into VEXOR and VEXOR is not a continuation,
  rebrand, or public release of Majium.
- **No Majium code, assets, or merged third-party code is copied into
  VEXOR**, in whole or in part, with or without renaming. Renaming or
  rewriting to disguise origin does not change ownership or licensing, and
  is prohibited here.
- Feature ideas may be discussed at the level of "what a performance mod
  should do"; implementations are designed and written independently for
  VEXOR and recorded below when they land.

## Clean-room rules

1. **No copying.** Do not copy source code, assets, or text from any other
   mod or project into VEXOR, whatever its licence, unless the inclusion is
   deliberate, licence-compatible, approved by the owner, and recorded in
   `CREDITS.md` and this file in the same commit. Default answer: write it
   ourselves.
2. **No impersonation.** VEXOR declares no `provides` for other mods, uses
   no other project's package names, and ships no nested jars or shaded
   upstream code.
3. **Public APIs only.** Implementation is based on Minecraft/NeoForge
   public APIs and observed game behaviour. Reading another project's
   source to replicate its design or code is out of bounds; if exposure
   happens, it is logged in the exposure registry and the affected work is
   redesigned or reassigned.
4. **Record as you go.** Every subsystem, dependency, and asset that lands
   gets an entry below: what it is, who wrote it, what it was based on, and
   its licence. "Unknown origin" is not an acceptable entry.
5. **Honest claims.** Performance statements require benchmark records.
   Unmeasured improvements are described as intentions, never results.

## Team and authorship

- **Ajay Pannu** — owner and in-game tester; copyright holder.
- **ChatGPT** — project lead and architecture reviewer.
- **Muse** — implementer.

Work is attributed to the team member who produced it in commit history and,
for subsystems, in the register below.

## Register

| Item | Origin | Based on | Licence |
|---|---|---|---|
| M0 clean-boot skeleton (mod entry, config/flag/profiler/watchdog shells, diagnostics) | Written for VEXOR by the implementer, reviewed by the lead | NeoForge public API; M0 plan in project docs | All Rights Reserved |
| README / CREDITS / PROVENANCE / IMPLEMENTATION-STATUS | Written for VEXOR | Project decisions recorded by the owner | All Rights Reserved |
| Runtime dependencies | Minecraft, NeoForge (not redistributed) | — | Their own licences |
| Third-party code/assets | None as of M0 | — | — |

## Licence

VEXOR is **All Rights Reserved**: Copyright (c) 2026 Ajay Pannu. No rights
to use, copy, modify, or distribute are granted without prior written
permission. This provenance record does not grant any licence; it documents
origin and process.

## Reference exposure register (2026-12-25 audit corrections)

Owner-provided reference: Majium Build 42 source zip
(`Majium-shahid-build-42_76_9o8b.zip`, private/personal-only, contains
merged third-party code; never publish/share, never extract into this
tree). Exposure in this correction pass was **filename inventory only**
(entry list read programmatically; no source, comments, constants,
textures, lang, or shader content read or copied; nothing extracted).
Inventory confirmed feature areas already in the parity ledger:
renderer/shaders/models, tick, memory (dedup/caches), batching,
culling, extra, immersive, leaks, light, orbs, recipes, worldgen, and
bundled upstream licence files. That inventory was used only to check
the 18 parity rows' behaviour descriptions and the beyond-Majium
backlog targets.

Per-feature exposure / implementation origin:

| Feature area | Reference exposure | VEXOR implementation |
|---|---|---|
| Renderer (row 1) | Inventory only (shader/model filenames exist) | None — MISSING, no code |
| Tick/memory/startup/recipes/AI/leaks/worldgen/spawn/light (rows 2,3,4,7,10,11,12,13,17) | Inventory only (mixin-config filenames) | Own pure logic classes written earlier for VEXOR, disconnected; no adapter |
| Culling/backs/distance (rows 5,14,18) | Inventory only | Own ClientCulling/OcclusionLogic/DistanceLogic, vanilla/NeoForge APIs |
| XP merge (row 8) | Inventory only (orbs mixin-config filename) | Own XpMergeLogic/XpOrbMerger |
| Skips/visual/settings (rows 15,16) | Inventory only (extra/batching filenames) | Own mixins, SettingsLogic/screen, AdaptiveEngine |
| Adaptive/compat/diagnostics (VEXOR-own) | None | Own code this pass |

No clean-room claim beyond this evidence: the implementer of this pass
saw the Majium 42 filename inventory (feature-area names), which is
recorded here as exposure. Implementation code in this pass was written
from the audit spec and vanilla/NeoForge APIs, not from Majium source.
Upstream licence obligations noted from inventory filenames (verify at
exact version before any future feature work; credit is not permission):
GPL-3.0 (MoreCulling, Immersive Optimization), LGPL-3.0 (Lithium,
ModernFix, ScalableLux), MIT (FerriteCore, FastSuite, AllTheLeaks,
AI Improvements, FlowSched), plus ImmediatelyFast/Noisium/Clumps
licence files present in the reference. VEXOR includes none of that
code, so no upstream licence text is reproduced in the jar; CREDITS.md
records inspiration-level credit only where true.
