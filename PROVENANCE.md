# Provenance and clean-room rules

This file records where VEXOR's code comes from and the rules that keep it
that way. It is part of the project's first-commit foundation and is updated
in the same commit as any change it describes.

## Origin

VEXOR is an independent implementation written for this repository. Its
architecture is designed from first principles, from the public
Minecraft/NeoForge APIs, and from behaviour-level feature descriptions —
not by porting, translating, or re-creating another mod's implementation.
Whether it may be called "clean-room" is governed by the exposure and
eligibility record below: as of 0.4.2-rc3 strict clean-room eligibility
is NOT evidenced for the audit-correction passes (see "Eligibility
ruling"), so no external clean-room claim is made until the owner/lead
record a Section 7.4 option per feature.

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

## Register (per subsystem, updated 0.4.2-rc3)

Every subsystem that has landed, per clean-room rule 4. "Implementer"
is the party of record for the code as it stands; exposure grades and
eligibility are in the next section and apply to these rows.

| Item | Origin / implementer | Based on | Licence |
|---|---|---|---|
| M0 skeleton (mod entry, module registry, early config, profiler/watchdog shells, diagnostics) | Written for VEXOR by Muse (Majhail), reviewed by lead | NeoForge public API; M0 plan in project docs | All Rights Reserved |
| Config (CLIENT/COMMON specs, volatile snapshot, per-field persist + retry queue, debouncer) | Written for VEXOR by Muse | NeoForge ModConfigSpec public API | All Rights Reserved |
| Entity occlusion culling (OcclusionLogic/Budget, ClientCulling, entity/BE render mixins) | Written for VEXOR by Muse | Vanilla render dispatch + block-state public APIs; behaviour-level feature description | All Rights Reserved |
| Distance culling + whitelist + painting/item-frame back culling | Written for VEXOR by Muse | Vanilla entity/BE public APIs | All Rights Reserved |
| Small skips (empty particle, FOV-when-off, tutorial) + toast hide + rain/snow toggle + particle cap | Written for VEXOR by Muse | Vanilla particle/toast/tutorial/weather public APIs | All Rights Reserved |
| XP orb merging (XpMergeLogic, XpOrbMerger, count accessor) | Written for VEXOR by Muse | Vanilla ExperienceOrb public API + own accessor mixin | All Rights Reserved |
| Settings UI (SettingsLogic, VexorSettingsScreen) + client commands | Written for VEXOR by Muse; layout is VEXOR's own | Vanilla Screen/widget public APIs | All Rights Reserved |
| Adaptive engine (AdaptiveLogic/PresetLogic/AdaptiveEngine) | Written for VEXOR by Muse | Java runtime/OS APIs, NeoForge ModList public API, own scoring heuristic | All Rights Reserved |
| Compat gating (CompatLogic, loader incompatible declarations) | Written for VEXOR by Muse | NeoForge loader metadata format; mod ids are public identifiers | All Rights Reserved |
| Mixin diagnostics (MixinDiagnostics/Log) | Written for VEXOR by Muse | Own code | All Rights Reserved |
| Disconnected pure-logic classes (tick/AI/recipe/memory/startup/leak/fog/animation/batching/light/worldgen/spawn/diagnostics logic) | Written for VEXOR by Muse; NOT wired, parity NOT_IMPLEMENTED | Behaviour-level descriptions only | All Rights Reserved |
| Build/CI (build.gradle verifyJar, GitHub Actions workflow) | Written for VEXOR by Muse | Gradle/ModDevGradle + GitHub Actions public docs | All Rights Reserved |
| Docs (README/CREDITS/PROVENANCE/status/parity/defect register) | Written for VEXOR | Project decisions recorded by the owner; Agent-2 independent review findings (2026-12-25) for the rc3 pass | All Rights Reserved |
| Runtime dependencies | Minecraft, NeoForge (not redistributed) | — | Their own licences |
| Third-party code/assets | None as of 0.4.2-rc3 (no shaded/bundled code, no nested jars, no third-party assets; lang file is VEXOR's own one line) | — | — |

## Licence

VEXOR is **All Rights Reserved**: Copyright (c) 2026 Ajay Pannu. No rights
to use, copy, modify, or distribute are granted without prior written
permission. This provenance record does not grant any licence; it documents
origin and process.

## Reference exposure register (2026-12-25 audit corrections + rc3 P1 pass)

Owner-provided reference: Majium Build 42 source zip
(`Majium-shahid-build-42_76_9o8b.zip`, private/personal-only, contains
merged third-party code; never publish/share, never extract into this
tree). Exposure in the rc2 correction pass was **filename inventory only**
(entry list read programmatically, including mixin-config filenames; no
source, comments, constants, textures, lang, or shader content read or
copied; nothing extracted). The rc3 P1 pass (this build) opened no Majium
material; its inputs were the Agent-2 independent code review of the rc2
tree (behaviour/defect-level findings) and VEXOR's own tree. However, the
implementing session's loaded context contains Majium history, which
carries exposure under the registry rules — a fresh session is not a
clean mind when memory/summaries are loaded.

### Exposure grading (per docs/VEXOR-CLEAN-ROOM-EXPOSURE-REGISTRY.md)

By the project's own registry, Majium merged-code inventories and mixin
target lists are **T3 structural exposure**, and Majium is T3 minimum for
any feature it contains. The implementing party (Muse / Majhail) is
therefore graded **T3 for every Majium-overlapping feature** below, both
from historical Majium work and from the rc2 filename inventory. A T3
actor may write specs or review; under strict reading they may not
implement that feature.

### Per-feature exposure / eligibility

| Feature area | Exposure of implementer of record | Section 7.4 option recorded | Eligibility |
|---|---|---|---|
| Renderer (row 1) | T3 (inventory: shader/model filenames) | None — no code exists | No implementation; nothing to rule on until assigned |
| Tick/memory/startup/recipes/AI/leaks/worldgen/spawn/light (rows 2,3,4,7,10,11,12,13,17) | T3 (inventory incl. mixin-config filenames; Majium history) | **None recorded** | **Not established** under strict rules; code is disconnected pure logic, parity NOT_IMPLEMENTED |
| Culling/backs/distance (rows 5,14,18) | T3 | **None recorded** | **Not established** |
| XP merge (row 8) | T3 (inventory: orbs mixin-config filename; Majium history) | **None recorded** | **Not established** |
| Skips/visual/settings UI (rows 15,16) | T3 | **None recorded** | **Not established** |
| Adaptive/compat/diagnostics/config/CI (VEXOR-own) | No Majium feature counterpart identified; implementer context still contains Majium history (project-scope T3 declared in registry seeding) | **None recorded** | **Not established** under strict project-scope reading |

### Eligibility ruling (honest state, 0.4.2-rc3)

No Section 7.4 option — (a) clean implementer from a sanitized spec,
(b) re-scoped feature, or (c) owner-accepted weaker evidence in writing —
has been chosen or recorded by ChatGPT (lead) + Ajay (owner) for any
feature above in the records available to this pass. This file cannot
fabricate that ruling, and owner approval does not erase taint. Until a
per-feature ruling is recorded:

- VEXOR must not be described externally as "clean-room" without the
  qualifier in this section. Accurate wording: "implemented for VEXOR
  from behaviour-level descriptions, the Agent-2 review spec, and
  vanilla/NeoForge APIs; the implementer had Majium Build 42 filename
  inventory exposure (T3) and Majium history in context; no copied code
  was found by the independent review; strict clean-room eligibility
  pending a recorded Section 7.4 ruling per feature."
- The rc2/rc3 correction passes were implemented by the exposed party.
  That is recorded here as weaker evidence, not hidden.
- Recommended next step for lead + owner: record option (a), (b) or (c)
  per feature in this table (option (c) requires Ajay's written
  acceptance; option (a) requires a demonstrably isolated implementer
  session with an input manifest).

No evidence of copied code: the Agent-2 independent review of the rc2
tree found all imports to be JDK / Minecraft / NeoForge / Mixin / SLF4J /
own `com.arzh.vexor` packages, no nested jars, no `provides`, no
third-party package names, and no assets beyond VEXOR's own lang line.
That is evidence about the tree, not proof of process eligibility.

Upstream licence obligations noted from inventory filenames (verify at
exact version before any future feature work; credit is not permission):
GPL-3.0 (MoreCulling, Immersive Optimization), LGPL-3.0 (Lithium,
ModernFix, ScalableLux), MIT (FerriteCore, FastSuite, AllTheLeaks,
AI Improvements, FlowSched), plus ImmediatelyFast/Noisium/Clumps
licence files present in the reference. VEXOR includes none of that
code, so no upstream licence text is reproduced in the jar; CREDITS.md
records inspiration-level credit only where true.

## Swarm integration wave 1 (0.4.3-rc4)

Only sections ruled Eligible (declared) in the swarm provenance
register (12, 17, 22, 23) were integrated. Provisional,
weaker-evidence and hold sections remain isolated in the swarm tree;
no eligibility is claimed for them and no clean-room claim is made.
Detail: docs/SWARM-INTEGRATION.md.
