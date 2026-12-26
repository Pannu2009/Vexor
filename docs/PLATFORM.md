# VEXOR platform layer — Minecraft 1.21.1 / NeoForge 21.1.x (lane 8)

Status: **compile-unverified sketch, runtime NOT_RUN.** Nothing here has
been compiled against Minecraft/NeoForge jars or booted in game. Every
uncertain API signature in the platform sources carries a numbered
`// VERIFY V-nn` comment; the full list is in `lanes/lane8-platform.md`.
Local/personal only — no push, no public release implied by this doc.

## Source layout

```
src/main/java/.../render/{core,sight,vault,bake,draw,blend,model,screen,host}
    pure-Java host + core (screen/ has 4 Minecraft-GUI files, also
    compile-unverified)
src/platform/java/com/arzh/vexor/client/render/host/mc/
    VexorClientEntry.java   NeoForge @Mod entrypoint sketch
    ChunkSnapshotter.java   ClientLevel section + border ring -> ArraySectionData
    ModelQuadAdapter.java   BakedQuad -> model.QuadDraft (+ AdaptedQuad)
src/main/resources/
    assets/vexor/lang/en_us.json          (existing)
    assets/vexor/shaders/core/vexor_terrain.{vsh,fsh}  (existing, unwired)
    META-INF/neoforge.mods.toml           (draft below, not yet placed)
```

`src/platform` is a **separate source root, excluded from the pure-Java
compile**. The pure tree must keep compiling and unit-testing with no
Minecraft jars. Only the mod compile (build sketch below) adds the
platform root. If a platform file ever needs a pure-tree change, the
pure change lands first with its own test; platform code never reaches
into pure internals.

Shared contract coded against (landed shapes): `host.snapshot`
SectionData/CellView/CellKind/ArraySectionData (lane 1),
`host.mesher` PaintedQuad (lane 2), `host.portal` PortalProducer
(lane 4, bake-time, not called from the entrypoint),
`host.settings` UnifiedSettings (lane 6),
`host.lifecycle` RendererOwnership/FailOpenGuard (lane 7),
`model.QuadDraft`/`SurfacePaint`, `screen.SettingsScreen`/
`SettingsAccess`/`PerfOverlay`.

## mods.toml draft

Place at `src/main/resources/META-INF/neoforge.mods.toml` when the mod
build exists. **One** `[[mods]]` entry. **No `provides`** — VEXOR does
not claim to be any other mod, and nothing may depend on it as a
stand-in for one.

```toml
modLoader = "javafml"
loaderVersion = "[4,)"
license = "All Rights Reserved"
# VERIFY V-60: NeoForge 21.1.x mods.toml keys — file name
# (neoforge.mods.toml vs mods.toml), loaderVersion range for 21.1.x,
# and whether "license" is required at top level.

[[mods]]
modId = "vexor"
version = "${file.jarVersion}"
displayName = "VEXOR"
displayTest = "IGNORE_ALL_VERSION"
description = "Client terrain renderer. Unleash the Performance."
authors = "Arzh"
# VERIFY V-61: displayTest placement/value in [[mods]]
# (IGNORE_ALL_VERSION = client-only mod, server need not have it, any
# version mismatch ignored), ${file.jarVersion} substitution, and the
# authors/description keys.

[[dependencies.vexor]]
modId = "neoforge"
type = "required"
versionRange = "[21.1,21.2)"
ordering = "NONE"
side = "CLIENT"

[[dependencies.vexor]]
modId = "minecraft"
type = "required"
versionRange = "[1.21.1,1.22)"
ordering = "NONE"
side = "CLIENT"
# VERIFY V-62: dependency table shape — type values
# (required/optional/incompatible/discouraged), versionRange syntax,
# ordering/side keys and values in NeoForge 21.1.x.

# Incompatibles: each of these also takes over part of terrain/entity
# rendering. Running two owners of the same passes corrupts frames or
# crashes; failing at load with a plain reason beats both. Reasons are
# written for the player, not as blame.
[[dependencies.vexor]]
modId = "sodium"
type = "incompatible"
versionRange = "*"
reason = "VEXOR and Sodium both replace terrain rendering; keep only one."
side = "CLIENT"

[[dependencies.vexor]]
modId = "embeddium"
type = "incompatible"
versionRange = "*"
reason = "VEXOR and Embeddium both replace terrain rendering; keep only one."
side = "CLIENT"

[[dependencies.vexor]]
modId = "iris"
type = "incompatible"
versionRange = "*"
reason = "Iris shader packs need their own terrain pipeline, which VEXOR replaces."
side = "CLIENT"

[[dependencies.vexor]]
modId = "entityculling"
type = "incompatible"
versionRange = "*"
reason = "EntityCulling and VEXOR both decide what gets drawn; running both can hide things that should be visible."
side = "CLIENT"

[[dependencies.vexor]]
modId = "chloride"
type = "incompatible"
versionRange = "*"
reason = "Chloride changes the same rendering settings VEXOR owns; keep only one."
side = "CLIENT"
# VERIFY V-63: "reason" key on incompatible dependencies (shown to the
# player?) and each modid spelling above against the real mods.
```

Notes:

- Incompatible declarations are the load-time fence. The entrypoint
  *also* checks the mod list at runtime (`otherRendererPresent`) and
  yields ownership to vanilla if one is somehow present — dependency
  resolution can be bypassed, ownership cannot be faked.
- No dependency on any renderer library, model API, or config library.
  Settings UI is VEXOR's own screen; config persistence is still an
  open gap (settings reset on restart until it lands).

## Hook plan — NeoForge events first, mixins only where no event exists

Rule: if NeoForge exposes an event, use it. A mixin is justified only
for vanilla internals with no event, and each mixin must be small,
client-only, and fail-open (a missed injection leaves vanilla running,
never a crash loop — see mixin config note).

| Need | Mechanism | Where |
|---|---|---|
| Mod construction, config screen | `@Mod` constructor + `IConfigScreenFactory` extension point | `VexorClientEntry` (event/registration, no mixin) |
| Client setup | `FMLClientSetupEvent` (mod bus) | entrypoint |
| Perf overlay draw | `RegisterGuiLayersEvent` (mod bus) | entrypoint — **not** a GameRenderer mixin |
| Per-frame render-stage point | `RenderLevelStageEvent` (game bus) | entrypoint; observation only in sketch |
| Per-tick dirty sweep | `ClientTickEvent.Post` (game bus) | entrypoint |
| VEXOR button on video settings | `ScreenEvent.Init.Post` (game bus), screen-type check | entrypoint — **not** an Options/VideoSettingsScreen mixin |
| World exit cleanup | `ClientPlayerNetworkEvent.LoggingOut` (game bus) | entrypoint |
| Shader registration | shader registration event on mod bus (`RegisterShadersEvent`, name/signature VERIFY V-64) | not yet wired; terrain shaders exist in resources only |
| **Section invalidation** (block changed → section dirty) | **mixin** into `LevelRenderer` section-dirty methods | no NeoForge event exists for this; see below |
| **Vanilla section draw suppression** (only when VEXOR owns + mesh ready) | **mixin** into `LevelRenderer` chunk-layer render | future; sketch cancels nothing |
| Overlay inside game renderer | — | avoided: GUI layer event covers it |
| Options screen open | — | avoided: screen init event covers it |

### Mixin plan (sketch only — no mixin code in this lane)

Package: `com.arzh.vexor.client.render.host.mc.mixin`, client-only.
Config draft (place at `src/main/resources/vexor.mixins.json`, declare
in mods.toml / manifest per loader convention — VERIFY V-65):

```json
{
  "required": false,
  "package": "com.arzh.vexor.client.render.host.mc.mixin",
  "compatibilityLevel": "JAVA_21",
  "client": ["LevelRendererDirtyMixin"],
  "injectors": { "defaultRequire": 0 }
}
```

- `required: false` + `defaultRequire: 0` is the fail-open choice: if a
  vanilla method moves, VEXOR loses its dirty signal (and must then
  stay on vanilla via ownership) instead of crashing the game. Trade:
  a silently-dead mixin looks like "VEXOR does nothing" — the boot
  checklist includes a dirty-signal check for exactly this.
- `LevelRendererDirtyMixin` (future): inject at the tail of the
  section-dirty entry points (`setSectionDirty`, `setBlocksDirty`,
  `allChanged` — exact names/signatures VERIFY V-66 against 1.21.1
  mappings), translate section coordinates to `SectionAddress`, call
  `VexorClientEntry.instance().markSectionDirty(...)`. Never cancel,
  never alter arguments: vanilla invalidation proceeds identically
  whether VEXOR owns rendering or not.
- Draw-suppression mixin (future, separate decision): only with
  ownership active *and* a ready mesh for that section, and only after
  boot tests prove the replacement draw. Not sketched in code here.
- No mixins into `GameRenderer`, options screens, chunk storage, or
  light engine in this plan. Light/model reads go through public API
  in `ChunkSnapshotter`/`ModelQuadAdapter`.

## build.gradle sketch (docs only — no build files written by this lane)

NeoForge 21.1.x, Minecraft 1.21.1, Java 21, ModDevGradle. Versions
marked VERIFY must be pinned against the real plugin/NeoForge releases
before first use; do not copy version numbers from memory into a real
build.

```groovy
// settings.gradle sketch:
//   pluginManagement { repositories { gradlePluginPortal(); maven { url = 'https://maven.neoforged.net/releases' } } }
//   rootProject.name = 'vexor'

plugins {
    id 'java-library'
    id 'net.neoforged.moddev' version '2.0.x'   // VERIFY V-67: current ModDevGradle version for 21.1.x
}

java.toolchain.languageVersion = JavaLanguageVersion.of(21)

sourceSets {
    main {
        java {
            srcDirs = ['src/main/java', 'src/platform/java']
            // Mod compile only. The pure-Java compile/test path must
            // keep excluding src/platform (and the 4 MC-GUI screen
            // files) so it runs with no Minecraft jars.
        }
        resources.srcDirs = ['src/main/resources']
    }
}

neoForge {
    version = '21.1.x'        // VERIFY V-68: pin exact 21.1.x build
    // parchment { mappingsVersion = '...' }  // optional; VERIFY V-69
    runs {
        client { client() }
    }
    mods {
        vexor { sourceSet sourceSets.main }
    }
}
// VERIFY V-70: ModDevGradle DSL shape above (neoForge.version, runs,
// mods/sourceSet wiring) against the pinned plugin version's docs.

repositories {
    maven { url = 'https://maven.neoforged.net/releases' }
}
// No renderer/model/config library dependencies. JUnit for the pure
// tests stays on the pure path only.
```

## Resources

- Lang: `assets/vexor/lang/en_us.json` exists (screen strings). The
  entrypoint's video-settings button reuses `vexor.screen.title`; no
  new keys added by this lane.
- Shaders: `assets/vexor/shaders/core/vexor_terrain.{vsh,fsh}` exist
  for the draw module's 32-byte layout. They are **not** registered
  with the game's shader system by this sketch; registration event +
  shader-instance JSON (if the vanilla core-shader format requires it)
  is VERIFY V-64 work, and the light curve/fog remain untuned (GAPS.md).

## Boot checklist (first real compile/boot, in order)

1. Pin versions: NeoForge 21.1.x build, ModDevGradle, mappings.
   Resolve every VERIFY V-nn against those mappings; delete each
   comment only when its signature is confirmed in the pinned jars.
2. Pure compile + unit tests still pass with `src/platform` excluded.
3. Mod compile with platform root included; fix signature drift in the
   platform files only (pure tree changes need their own tests).
4. Place `neoforge.mods.toml` (+ mixin config if mixins exist by
   then); confirm the mod list shows one VEXOR entry, client-only,
   no `provides`.
5. Boot client to title screen. Confirm log line: entry registered,
   owner + reason. No crash with VEXOR present but disabled.
6. Open Mods → VEXOR → config: settings screen opens, Apply/Done/Esc
   behave (draft discard on Esc), values survive screen reopen
   (persistence across restart is a known gap until config lands).
7. Open vanilla Video Settings: VEXOR button present, does not cover a
   vanilla control, opens the same screen, returns to video settings.
8. Load a world (vanilla still rendering — sketch draws nothing):
   no crash, no frame corruption, perf overlay toggles from settings.
9. Ownership: disable VEXOR in settings → owner reports vanilla;
   re-enable → owner reports VEXOR (observation only). Install an
   incompatible mod in a throwaway profile → load-time incompatibility
   message with the plain reason; remove it after.
10. Fail-open drill: force a hook failure in a debug build → guard
    trips, owner falls back to vanilla, game keeps running, one log
    line, no repeated spam.
11. Snapshot check (debug command or test harness, not shipped UI):
    snapshot a known section (stone/air/water/leaves/glass border)
    and diff CellKind/fullCube/light/tint against the mapping table in
    `ChunkSnapshotter`; check an unloaded-neighbour border reads air.
12. Model check: adapt a known tinted cutout quad (e.g. leaves) and a
    translucent quad (glass); verify colour channel order (red vs
    blue), light unpack, tint applied exactly once, face mapping.
13. Only after 1–12: wire bake/draw takeover behind the existing
    ownership + guard gates, one pass at a time (opaque first),
    re-running this checklist each step. Runtime status stays
    NOT_RUN until a boot actually happens and is recorded.
