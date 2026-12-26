# VEXOR

**Unleash the Performance.**

VEXOR is an independent performance mod for Minecraft 1.21.1 on NeoForge (Java 21),
built low-end-hardware first. Correctness and stability come before any
performance claim, and no claim is published without a measured, repeatable
benchmark behind it.

Repository: https://github.com/Pannu2009/Vexor

## Current status: 0.5.1-rc6 renderer scheduler (eligible sections 12/17/22/23 only), M8 RC NOT approved, runtime NOT_RUN, parity 0/18

21 of 25 swarm sections are provenance-isolated pending Section 7.4 rulings; see docs/SWARM-INTEGRATION.md.

Historical note: M0 was foundation only (no optimization features). The
current build is past M0: culling, small skips, particle cap, XP orb
merging, settings UI and adaptive presets are wired; renderer replacement
is still missing and most parity rows are NOT_IMPLEMENTED/PARTIAL (0/18
accepted). See docs/PARITY-MATRIX-M4.md.

Runtime verification is **NOT_RUN** for this build: it has not been
booted in-game yet. Parity accepted 0/18; renderer replacement missing
(rc6 = dirty-section intercept + priority re-issue to vanilla within a
render-frame budget; renderer culling/batching disconnected — see
docs/RENDERER-RC6.md); light engine excluded v1. Compat policy is a
single decision in CompatLogic: HARD ids loader-blocked in
neoforge.mods.toml, FEATURE_OVERLAP ids soft-gated at boot, enforced
by tests + verifyJar. See docs/PARITY-MATRIX-M4.md.
A passing CI build alone does not pass M0; the gate also requires the owner
to boot the exact jar (menu, world, dedicated server, config fallback, and
removal/re-add round trip) and record the result. Until that happens, treat
every statement about VEXOR behaviour as a design intention, not a result.

See `IMPLEMENTATION-STATUS.md` for the honest, dated state of the project.

## What VEXOR is not

- **Not Majium.** Majium is a separate, private project. It is not renamed
  into VEXOR, its code is not copied into VEXOR, and nothing from Majium's
  merged third-party code is used here. Exposure/eligibility record:
  the implementer had Majium Build 42 filename-inventory exposure (T3)
  and Majium history in context; strict clean-room eligibility is pending
  a recorded Section 7.4 ruling per feature — see PROVENANCE.md. No
  unqualified clean-room claim is made until then.
- **Not a fork or repackage** of any existing optimization mod. VEXOR does
  not bundle, shade, or impersonate other mods, and it declares no
  `provides` for mods it does not implement (for example, it does not claim
  to provide Sodium or Indium).
- **Not benchmarked yet.** There are no VEXOR FPS numbers. Any number you
  see elsewhere that is not linked from this repo's benchmark records is not
  a VEXOR result.

## Team

- **Ajay** — owner and in-game tester. Final decisions and runtime sign-off.
- **ChatGPT** — project lead and architecture reviewer.
- **Muse** — implementer (code, build, and repository work).

## Licence

**All Rights Reserved.** Copyright (c) 2026 Ajay Pannu. No licence is granted
to use, copy, modify, merge, publish, distribute, sublicense, or sell this
software or its assets, in whole or in part, without prior written permission
from the copyright holder. Viewing this repository does not grant any of
those rights. Minecraft, NeoForge, and any other third-party components
remain under their own licences; see `CREDITS.md` and `PROVENANCE.md`.

## Provenance

What may be read, what may never be copied, exposure grades, eligibility
state, and how sources are recorded are documented in `PROVENANCE.md`.
Credits are in `CREDITS.md`.
