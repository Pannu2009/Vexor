# VEXOR — Architecture

Independent optimization engine, NeoForge 1.21.1, Java 21, one jar, one mod entry, no jar-in-jar, no shaded third-party optimization code. Demonic/infernal identity, plain words.

## Principles
Core pure Java/no Minecraft dependency; adapters own game contact. Server authority absolute — client skips presentation only. Every feature independently disableable, fail-open to vanilla. No unbounded queue/cache/pool. Measure before optimizing. Events first, mixins only where needed, one mixin config per module. Core/render mixins fail loud; tick/memory/culling/batching/world fail soft (feature off + log + settings shows disabled); compat skip silently with reason recorded.

## Module structure
```text
com.arzh.vexor
├─ core/      lifecycle, module registry, flags, presets, hardware detect, budgets, profiler, watchdog
├─ render/    dirty registry, rebuild scheduling, section store, mesher        [client]
├─ culling/   entity/BE/particle/leaf/distance, fail-open                       [client]
├─ batching/  HUD/text/item batching, small skips                               [client]
├─ tick/      AI/BE tick policy, XP merge, recipe cache
├─ memory/    dedup, lazy loading, leak guards, bounded caches
├─ world/     worldgen allocation, lighting scheduling, spawn-chunk policy
├─ compat/    one subpackage per target mod, detection+gating only
├─ config/    early.properties kill switches + NeoForge TOML, migration
├─ overlay/   FPS Box, settings screen                                          [client]
├─ api/       stable public surface for addons (later)
└─ mixin/<module>/  mixins beside their module
```
Dependency direction one-way: neoforge entry → client/server/mixin/compat → core. Core depends on nothing. Client classes never loaded on dedicated server.

## Core interfaces
```java
interface VexorModule { ModuleId id(); ModuleSide side(); void init(ModuleContext ctx);
  void onConfig(ConfigSnapshot cfg); void shutdown(); Health health(); }
interface TickBudget { long remainingNanos(BudgetClass c); boolean tryConsume(BudgetClass c,long est);
  void beginFrame(long deadline); BudgetReport endFrame(); }
interface WorkScheduler { boolean submit(Priority p,Runnable t,CancellationToken tok); int pending(Priority p); }
interface FeatureGate { boolean enabled(FeatureId id); GateReason reason(FeatureId id); }
interface ProfilerSink { void record(SectionId s,long nanos); void counter(CounterId c,long d); MetricsSnapshot snapshot(); }
interface ConfigSource { ConfigSnapshot current(); void subscribe(Consumer<ConfigSnapshot> l); }
interface CullCheck<T> { CullResult check(T subject, CullFrame frame); } // never throws; doubt=RENDER
interface RendererBackend { RendererMode mode(); void onSectionDirty(long key,DirtyReason r);
  void beginFrame(FrameContext f); void scheduleWork(FrameBudget b); void shutdown(); }
interface BoundedCache<K,V> extends AutoCloseable { V get(K k); void put(K k,V v); void clear();
  long estimatedRetainedBytes(); long maxRetainedBytes(); long hits(); long misses(); long evictions(); }
interface LifecycleScope extends AutoCloseable { <T extends AutoCloseable> T register(T r); void close(); }
```
Records/sealed types, immutable config snapshots swapped atomically, no mutable static state across modules. Threading: render/server never block on VEXOR locks; workers bounded `min(2,cores/4)`, never touch live game objects, publish immutable snapshots. On 2 cores: 1 chunk builder, sync staggered culling, no parallel recipe matching.

## Subsystems (purpose → acceptance)
- **Renderer S1 vanilla-preserving:** dirty coalescing, priority+ageing, upload/frame budgets. Accept: no visual change, teleport load no worse, p95/p99 not regressed, ATM Lite correct.
- **Renderer S2 section store/mesher:** immutable snapshots+halo, palette+short indices, conservative connectivity, per-section fallback with reason codes, no greedy meshing v1, translucent separate. Accept: golden scenes, fluids/custom models fallback not holes.
- **Culling:** occlusion full-cubes only, exemptions, hysteresis, TTL cache miss=render. Accept: zero false culls, counters checked/culled/fail-open.
- **Batching/skips:** HUD/text/item pixel-identical, flush before state reads; skips default vanilla. Accept: screenshot diff, ordering, reload safe; failing piece default-off.
- **Tick/AI/recipes/XP/BE:** less work > more threads; no lost/duplicated work, deterministic ordering, server-thread mutation, bounded queues per subsystem with deadlines/fairness; AI path cache invalidation on block change, unreachable backoff, no detection/target/timing change default; recipe immutable snapshot generations, atomic reload publish, deterministic priority, unknown types fallback, 1 worker on 2 cores; XP merge conserves total exactly; BE sleep/wake on neighbour/inventory/redstone. Gameplay-changing throttles opt-in default off, never in presets. Accept: state-hash/conservation oracles, p95/p99/worst tick, MSPT no >3% regression empty, improvement claims ≥10% median.
- **Memory/startup/leaks:** caches ≤48MiB total, VEXOR retained ≤64MiB, heap ≤80% normal, zero swap growth, deferred slices ≤4ms client, leak cycles return to baseline, forced-eviction correctness.
- **Worldgen/lighting/spawn:** seed-parity hashes, vanilla light propagation + scheduling/coalescing, spawn policy opt-in ticket-layer only, explain() diagnostic. No light replacement v1.
- **Config/presets/GUI/overlay:** INFERNO/EMBER/OVERLORD + plain meaning, confirm diff, undo, Custom on manual change, solid panels, override renderBackground (no blur), autosave no Save button, FPS Box real numbers only, Less Motion.
- **Compat:** provides nothing fake; incompatibles declared plain; partial overlap tested one at a time.
- **Benchmark:** correctness gate blocks perf claim; 5 reps; frame-time primary; INVALID_BASELINE for broken Majium scenes.

## Config
Two layers only: `early.properties` (mixin kill switches pre-config) + NeoForge client/common TOML. Presets write both. Bad value → safe default + log, never crash. Restart-only labelled. No hidden gameplay change.

## Identity
Obsidian #0E0D10, ash panels, bone-white text, ember #FF4D24 accent. Geometric V blade logo. No pentagram/skull/gore/fake Latin. Settings pages plain: Start Here, See Far, Pretty, Fast, Screen, FPS Box, Expert (Careful). Not Sodium GUI layout/names.

## CI verifyJar
One [[mods]], no nested jars, no upstream packages, mixin config↔class both ways, no fake provides, reflective strings resolve, SHA-256 printed. Runtime not tested until Ajay boots exact SHA.
