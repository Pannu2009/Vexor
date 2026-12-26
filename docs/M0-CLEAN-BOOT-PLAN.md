# VEXOR — M0 Clean Boot Skeleton Plan (plan only, no code until approval)

NeoForge 1.21.1, Java 21, one jar, one mod entry, repo https://github.com/Pannu2009/Vexor. No optimization features. Status NOT_RUN; CI alone never passes M0, runtime separate.

## Non-goals
No renderer/culling/tick/memory/batching/world code, no mixins at all in M0, no GUI/presets/FPS Box, no blocks/items/entities/registry content, no world/save data, no compat, no provides, no jar-in-jar/shading, no gameplay/visual/perf change.

## Structure
Single Gradle project, ModDevGradle, wrapper pinned. `com.arzh.vexor`: VexorMod (one @Mod), core, config, diagnostics, profiler, watchdog, client bootstrap guarded. Future packages empty/absent until phase. Resources META-INF/neoforge.mods.toml exactly one [[mods]] vexor, lang, icon. Tests pure Java JUnit. Core/config-snapshot/profiler/watchdog import no Minecraft/NeoForge (CI scan). Client classes only behind dist guard, dedicated server never loads them. Zero runtime deps beyond MC/NeoForge.

Boot: construct fail-loud core → early.properties safe defaults → register CLIENT+COMMON TOML → explicit module registry side-filtered dependency-checked → init isolated non-core failures FAILED/off/boot continues → client init physical client only → immutable config snapshot → one INFO summary → reverse idempotent shutdown. Exactly one inert core module proves lifecycle.

## Registry/config/flags/logging/profiler/watchdog shells
Explicit list, no scanning/ServiceLoader/reflection. ModuleId/side/deps frozen, states REGISTERED→INIT→READY/DISABLED/FAILED→SHUTDOWN, health OK/DEGRADED/DISABLED/FAILED/UNKNOWN + reason enum, ModuleContext no mutable statics. Core/render fail loud mechanism, others fail soft, compat silent reason.
Two-layer config: config/vexor/early.properties (safe_mode, module kill, verbose; bad/missing defaults+WARN) + vexor-client/common.toml shell keys only. FeatureId metadata owner/side/default/restart/gameplay/description. Precedence safe mode > early kill > compat stub > TOML > default, always GateReason. Immutable snapshot generation, bad reload keeps last good, restart flags pending vs active. No presets M0.
Logger VEXOR per-module, INFO boot/state only, rate-limited repeats, no per-tick/frame, no personal data. Diagnostics snapshot single source.
Profiler ProfilerSink no-op default + bounded preallocated ring, fixed enums, no hooks wired M0.
Watchdog observe-only, injected clock, no thread, no sources = no alarms, cannot disable/kill/exit M0.

## CI verifyJar
Clean checkout exact SHA, pinned JDK21 wrapper, ./gradlew clean build, cold-cache pass before tag, one distributable jar version=metadata=tag. Inspect in-jar neoforge.mods.toml: id vexor, expanded version, honest ranges, entrypoints exist, icon exists, no template leftovers. No nested jars, no shaded upstream packages, provides absent/empty specifically no sodium/indium, no impersonating packages. Mixin: none M0; later config↔class both ways, client/common split, required loud, refmap. Core purity + client-reference scans. SHA-256 computed, uploaded, tester verifies exact jar; commit+CI URL+filename+SHA = M0 identity.

## Runtime acceptance (Ajay boots exact SHA)
Menu: alone reaches title, one VEXOR mod entry, log init no mixin/ERROR/WARN spam, clean quit. World: new world create/enter/play/save/rejoin, no visual/gameplay diff, log+screenshot. Dedicated server boot/world/shutdown no client loading, no client config. Config first-boot files, corrupt TOML/early fallback, safe_mode disables non-core reason, live reload generation, restart pending. Diagnostics/profiler idle/watchdog zero-source 5-min no warnings, forced failure module FAILED boot continues dump.
Removal: backup world, remove jar, load no missing entries/corruption, terrain/player/time intact; re-add round trip; reverse world without→with clean.
Clean-room: CREDITS/PROVENANCE/rules first commit, Majium untouched, LICENSE: All Rights Reserved, owner-selected 2026-12-25, zero runtime deps recorded.
Open blockers to done (not skeleton writing): license: All Rights Reserved (owner-selected 2026-12-25), NeoForge pin vs ATM10 Lite, public confirm, early.properties path freeze, watchdog observe-only confirm.
