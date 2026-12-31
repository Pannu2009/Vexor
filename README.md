# Vexor

Vexor is a Minecraft 1.21.1 client optimization mod for NeoForge 21.1.x.
Version 26.6. 1046 files / 937 Java, organized by module, with per-module licence files under `licenses/`.

26.5 RAM reduction: deduplication via bounded weak canonical tables (one shared copy, released with its owner), post-load scratch release, compact primitive storage (long-keyed maps/sets, packed bitsets, de-boxed interner), and dead-memory cleanup (unbounded registries capped, stale state cleared on unload).

26.6 settings UI: restored settings screen (own code) with a category sidebar, compact label/control rows in a scrolling list, search across categories, and per-row/per-category reset, over the same ChronicExtra settings model; overlay corner/size are now exposed rows. Setting defaults and restart-required behaviour are unchanged from 26.5.

## Build requirements

- Java 21
- Gradle wrapper included in this repository

## Build

Run `./gradlew build` on Linux/macOS or `gradlew.bat build` on Windows.
This also runs the regression tests under `src/test/java` (scheduler,
cache, thread coordination and mixin-config audits; no Minecraft runtime).

## Project layout

- `common/` — shared implementation and resources (618 files)
  - `common/src/main/java/com/arzh/vexor/` — modules: `chronicextra`
    (settings GUI/config), `chronictick`, `chronicx`, the Chronic
    suite (`chroniccore`, `chronicbrain`, `chroniccompact`, `chroniccache`,
    `chronicstore`, `chronicdisk`, `chronicload`, `chronicstream`),
    `cullforge`, `debugmodule`, `leakseal`, `lightforge`, `memoryfix`,
    `mindtrim`, `orbmerge`, `quickcraft`, `runtime`, `swiftdraw`,
    `taskflow`, `workload`,
    `terrainforge`, `ticktrim`, `trimkit`
  - `common/src/main/java/com/arzh/chronicx/` — ChronicX config, FRAPI,
    GUI and Lane C packages
  - `common/src/main/resources/` — mixin configs, ChronicX shaders, assets
- `neoforge/` — NeoForge integration (340 files)
  - `neoforge/src/mod/java/com/arzh/vexor/` — `chronicextra` (settings
    screen), `dynamicfix`, `neoforge`
    (mod entrypoint), `chronicx`, `cullforge`, `memoryfix`,
    `orbmerge`, `overlay`, `swiftdraw`, `terrainforge`, `ticktrim`
  - `neoforge/src/main/java/com/arzh/vexor/service/` — service locator
    and workarounds
- `assets/` — top-level game assets and embedded FFAPI dependency jars
  (25 files)
- `licenses/` — per-module licence files, other-component licences, plus
  `THIRD-PARTY-NOTICES.md` and `PROJECT-LICENSE.md` (32 files)
- `src/test/java/` — regression tests (18 files)
- `.github/workflows/build.yml` — CI build

Total: 1046 files, 937 Java.

ChronicX is the terrain renderer in this tree, with vanilla fallback
per layer. Default mode is `suppress` from ChronicExtra config;
override with `-Dvexor.chronicx.mode=off|observe|suppress`.
Standalone Sodium is declared incompatible. See
`licenses/THIRD-PARTY-NOTICES.md` before redistribution.

## Architecture

See [docs/architecture-3.0.md](docs/architecture-3.0.md) for the
dependency diagram, the Minecraft → ChronicBrain scheduler lifecycle
(resource monitoring and decisions), cache flow, the five ChronicX
stages, and the Chronic module table.
