# VEXOR

**Unleash the Performance.**

VEXOR is a clean-room performance mod for Minecraft 1.21.1 on NeoForge (Java 21),
built low-end-hardware first. Correctness and stability come before any
performance claim, and no claim is published without a measured, repeatable
benchmark behind it.

Repository: https://github.com/Pannu2009/Vexor

## Current status: 0.4.1-rc2 audit-correction build, M8 RC NOT approved, runtime NOT_RUN

M0 is foundation only. It proves the project can build, boot, and be removed
cleanly. **M0 contains no optimization features** — no renderer changes, no
culling, no tick/memory/batching changes, no mixins, no GUI or presets, no
gameplay or visual change, and no performance effect of any kind. Anyone
installing an M0 build should expect vanilla behaviour, because that is all
M0 is allowed to do.

Runtime verification is **NOT_RUN** for this build: it has not been
booted in-game yet. Parity accepted 0/18; renderer replacement missing;
light engine excluded v1. See docs/PARITY-MATRIX-M4.md.
A passing CI build alone does not pass M0; the gate also requires the owner
to boot the exact jar (menu, world, dedicated server, config fallback, and
removal/re-add round trip) and record the result. Until that happens, treat
every statement about VEXOR behaviour as a design intention, not a result.

See `IMPLEMENTATION-STATUS.md` for the honest, dated state of the project.

## What VEXOR is not

- **Not Majium.** Majium is a separate, private project. It is not renamed
  into VEXOR, its code is not copied into VEXOR, and nothing from Majium's
  merged third-party code is used here. VEXOR is written independently,
  clean-room.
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

How VEXOR is kept clean-room — what may be read, what may never be copied,
and how sources are recorded — is documented in `PROVENANCE.md`. Credits are
in `CREDITS.md`.
