# GAPS

Runtime status: **NOT_RUN** — nothing booted in Minecraft.
Compile status: pure-Java parts compile + all unit tests pass on JDK 21.
The 4 Minecraft-GUI files in screen/ are compile-unverified (no MC jars).

## Missing (spec §8 — platform/build part did not complete)
- NeoForge entrypoint, mixin configs/mixins, mods.toml, build files
  (build.gradle/settings.gradle/gradle.properties), config persistence.
  Consequence: tree does not yet compile as a standalone mod; pure-Java
  core compiles standalone, GUI layer needs MC jars + mappings check.
- core.VexorSettings → screen.SettingsAccess adapter.
- PerfOverlay wiring (who calls PerfSampler.onFrame, overlay gating).

## Partial / integration gaps
- bake: no SectionSnapshot implementation backed by real chunk data;
  no camera-move reprioritisation sweep; outcomes deliver on worker threads.
- sight: portal masks must be computed during baking; no temporal coherence.
- draw: no LWJGL GlBridge implementation; shaders not wired into MC shader
  system; light curve/fog untuned; per-quad (not per-vertex) light.
- blend: intersecting/large translucent quads can order wrong (documented
  trade-off); geometry changes need caller reset().
- screen: slider click-to-set (no drag), wheel-only scroll, search matches
  option ids not localised labels, CPU% whole-process.
- model: no Minecraft-facing model adapter; no per-vertex AO channel;
  paint packing assumes ≤16 SurfaceKind constants (validated).
- vault: no persistence/compression; eviction scan O(bucket count);
  whole-bucket LRU retention trade-off documented.
- Duplicate simple name `MeshPayload` in bake and vault packages.

## Host layer gaps (2026-12-26)
- Platform/MC adapter + LWJGL bridges compile-unverified (no MC/LWJGL jars);
  55 VERIFY points in lanes/lane8-platform.md.
- No bake/draw wiring into a live game yet; draw hook observation-only.
- Atlas UV mapping, per-vertex AO/light, water/lava interface face missing.
- Duplicate MeshPayload (bake vs vault) and QualityPreset (core vs screen)
  still present; host UnifiedSettings reconciles at its layer only.
- Module bugs found by lane10 (ArenaAllocator wrong-size free, UploadRing
  stuck READY, BakeQueue listener drop, BakeCrew close leaks) not yet fixed.
