# VEXOR — Implementation Status

Updated 2026-12-25. Honest state only: if it is not recorded here as done
and verified, it is not done.

## Team

- **Ajay** — owner and in-game tester (final decisions, runtime sign-off).
- **ChatGPT** — project lead and architecture reviewer.
- **Muse** — implementer.

## Licence

**All Rights Reserved** (Copyright (c) 2026 Ajay Pannu). No open-source
licence has been granted. Majium remains a separate, private project and is
not part of VEXOR; no Majium code or assets are used here. See
`PROVENANCE.md` and `CREDITS.md`.

## Current milestone: M0 — clean boot skeleton

Goal: a jar that builds in CI, boots to menu and world alone, loads on a
dedicated server without client classes, handles missing/corrupt config by
falling back to safe defaults, and can be removed and re-added without
harming a world.

**M0 contains no optimization.** No renderer, culling, tick, memory, or
batching changes; no mixins; no GUI, presets, or FPS display; no blocks,
items, entities, or world data; no gameplay, visual, or performance effect.
Config, feature-flag, profiler, watchdog, and diagnostics exist as inert
shells only. Performance work begins in later milestones, behind benchmark
gates.

### M0 checklist

- [ ] Repository skeleton committed (single Gradle project, one mod entry)
- [ ] README, CREDITS, PROVENANCE, IMPLEMENTATION-STATUS in repo
- [ ] CI build passes from a clean checkout; jar verified (one `[[mods]]`
      entry, no nested jars, no `provides`, version matches metadata)
- [ ] Runtime boot test by Ajay on the exact CI jar (menu, world,
      dedicated server, config fallback, removal/re-add)
- [ ] M0 gate signed off by Ajay + ChatGPT

## Verification state

| Area | State |
|---|---|
| Runtime (in-game boot) | **NOT_RUN** |
| Benchmarks | **NOT_RUN** — no VEXOR performance numbers exist |
| Compatibility (modpacks, other mods) | **NOT_RUN** |
| CI build | Recorded per-commit in CI; CI alone never passes M0 |

No jar has been booted in-game yet, so there are no runtime results, no FPS
figures, and no compatibility claims. Numbers from any other project
(including Majium) are not VEXOR results and must not be presented as such.

## What does not exist yet

Optimization features of any kind, a public release, CurseForge/Modrinth
pages, shader support, and dedicated-server performance features. Each
arrives only in its own milestone, after its correctness and benchmark
gates pass.

## Next step

Finish the M0 skeleton, get a clean CI jar, and have Ajay run the runtime
boot checklist on that exact jar. Only after M0 sign-off does optimization
work begin.

## M0 delivery 2026-12-25
- Commits: dcc7e38 docs/licence, b4b1dae skeleton, 58117c3 CI+wrapper, d4bfb54 CI tarball fetch (SHA-256 repo breaks actions/checkout).
- CI run 51883636606 success: gradle clean build verifyJar, unit tests passed in build.
- Jar vexor-0.0.1-m0.jar 22392 bytes sha256 13eb01f0a23882db81acba32210d6839caef82e7b249f5d0a682f8454427fd89, 31 entries, one [[mods]] vexor, no nested jars, no provides.
- Runtime NOT_RUN: menu/world/save/reload/removal/dedicated-server await Ajay boot of exact SHA. M0 not passed until then.
- No public release build published; CI artifact only.
