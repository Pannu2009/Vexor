# Vexor Architecture 3.0

Vexor is a Minecraft 1.21.1 client optimization mod for NeoForge 21.1.x
(version 26.1). This document describes how the Chronic suite and the
ChronicX terrain renderer fit together: who depends on whom, how the
runtime lifecycle flows from Minecraft into the ChronicBrain scheduler,
how caches move data, and the five stages of a ChronicX frame.

Source layout: shared code under
`common/src/main/java/com/arzh/vexor/` (plus `com/arzh/chronicx/` for
ChronicX config/FRAPI/GUI), NeoForge integration under
`neoforge/src/mod/java/com/arzh/vexor/`. Per-module licences live under
`licenses/<module>/`.

## 1. Dependency diagram

Arrows point from a module to what it depends on. `ChronicCore` is the
shared contract layer (pressure state, metrics, logging, gates);
`ChronicBrain` is the only module that decides, and it acts only through
the owning modules' interfaces. Nothing in the suite depends on
Minecraft types directly — host signals enter through adapters in the
NeoForge tree.

```mermaid
flowchart TD
    MC[Minecraft 1.21.1 client]
    NF[NeoForge integration<br/>neoforge/ entrypoint, mixins, host adapters]
    EXTRA[ChronicExtra<br/>settings GUI / config]
    X[ChronicX<br/>terrain renderer]
    TICK[ChronicTick<br/>tick optimization]
    BRAIN[ChronicBrain<br/>pressure manager / scheduler]
    CORE[ChronicCore<br/>pressure state, metrics, gates, log]
    CACHE[ChronicCache<br/>weighted / segmented / dedup caches]
    LOAD[ChronicLoad<br/>bounded load scheduler]
    COMPACT[ChronicCompact<br/>packed primitive structures]
    STREAM[ChronicStream<br/>backpressure stream]
    STORE[ChronicStore<br/>blob store]
    DISK[ChronicDisk<br/>derived-data disk cache]

    MC --> NF
    NF --> EXTRA
    NF --> X
    NF --> TICK
    NF --> CORE
    EXTRA --> X
    EXTRA --> BRAIN
    BRAIN --> CORE
    BRAIN --> CACHE
    X --> CORE
    X --> COMPACT
    X --> CACHE
    CACHE --> CORE
    LOAD --> CORE
    STREAM --> CORE
    STORE --> DISK
    STORE --> CORE
    DISK --> CORE
    COMPACT --> CORE
    TICK --> CORE
```

Rules that keep the graph acyclic in practice:

- `ChronicCore` depends on no other Chronic module; it only defines
  contracts (`PressureState`, `PressureStateMachine`, `MetricsSnapshot`,
  `PressureListener`, `MemoryTrimmer`, `MeshingGate`, `DistanceCap`,
  `ChronicLog`).
- `ChronicBrain` reads metrics and dispatches actions; it never owns
  cache, mesh, or world data itself.
- Every other module can run with the brain disabled (fail-open): a
  brain fault disables the brain for the session and the game continues
  untouched.

## 2. Lifecycle: Minecraft → ChronicBrain scheduler → monitoring → decisions

`ChronicSuiteInit` (in ChronicCore) owns suite lifecycle: fail-open
init, an observe-only brain sampled on a daemon fixed-delay executor
(thread `vexor-chronicbrain-sampler`, low priority), and explicit
shutdown. The brain samples every 250 ms by default, scores pressure
0–100, and drives a five-state hysteresis machine
(`NORMAL` → `WATCH` → `PRESSURE` → …). Observe-only is the default:
sample, score, state, log — no actions are dispatched until config
says so.

```mermaid
sequenceDiagram
    participant MC as Minecraft client
    participant NF as NeoForge entrypoint
    participant INIT as ChronicSuiteInit (ChronicCore)
    participant SCHED as Sampler executor (daemon, fixed-delay)
    participant BRAIN as ChronicBrain
    participant SAMPLER as PressureSampler / MetricsSource
    participant MODS as Owning modules (Cache, X, Load…)

    MC->>NF: mod construction / client setup
    NF->>INIT: init()
    INIT->>INIT: create CacheRegistry, ChronicStore,<br/>BoundedLoadScheduler, ChronicStream
    INIT->>BRAIN: builder(config, PressureSampler).log(...).trimmer(...).build()
    INIT->>BRAIN: start()
    INIT->>SCHED: scheduleWithFixedDelay(tick, sampleIntervalMs)
    loop every sample interval (default 250 ms)
        SCHED->>BRAIN: tick(nowMs)
        BRAIN->>SAMPLER: sample host signals (heap, GC, frame, queue depths)
        SAMPLER-->>BRAIN: MetricsSnapshot
        BRAIN->>BRAIN: PressureScore 0–100 → PressureStateMachine (hysteresis)
        alt observe-only (default)
            BRAIN->>BRAIN: log state change / rate-limited summary only
        else actions enabled and state rising
            BRAIN->>MODS: ActionLadder, cheapest first<br/>(trim caches, gate meshing, cap distance…)
            MODS-->>BRAIN: applied / isolated failure (never fatal)
        else pressure falling
            BRAIN->>MODS: restore caps gradually
        end
    end
    MC->>NF: client shutdown
    NF->>INIT: shutdown()
    INIT->>SCHED: cancel future, stop executor
    INIT->>BRAIN: stop, best-effort restore caps
```

Safety contract (from `ChronicBrain`):

- Never discards gameplay state, never rewrites saved settings, never
  calls `System.gc()`.
- Fail-open: an internal fault disables the brain for the session,
  best-effort restores caps, and logs through the DebugModule-shaped
  `ChronicLog` hook. A throwing module/listener is isolated, not fatal.
- Logging is rate-limited: state changes and actions, plus one summary
  line per interval while in `WATCH` or above.
- `tick(long)` is driven from one low-priority timer thread and is not
  thread-safe by design.

## 3. Cache flow

Caches are registered centrally so the brain can shed memory through
one interface (`MemoryTrimmer` → `CacheRegistry.trimAllToFraction` /
`clearSoftCaches`) without knowing cache internals. Hot data stays in
memory caches; derived, recomputable data can spill through
ChronicStore to ChronicDisk. Gameplay state is never cached-and-dropped
— only derived data passes the `DerivedDataGuard`.

```mermaid
flowchart LR
    REQ[Requester<br/>meshing / load / render]
    REG[CacheRegistry<br/>ChronicCache]
    W[WeightedCache<br/>byte-weighed, Weigher]
    SEG[SegmentedCache]
    DEDUP[DedupCache]
    STORE[ChronicStore<br/>BlobHandle, ResourceKind]
    BRIDGE[ChronicStoreDiskBridge]
    DISK[ChronicDisk<br/>CacheKey, DerivedDataGuard]
    BRAIN[ChronicBrain<br/>via MemoryTrimmer]
    METRICS[CacheMetrics]

    REQ -->|lookup| REG
    REG --> W
    REG --> SEG
    REG --> DEDUP
    W -->|miss: recompute or load| REQ
    SEG -->|cold derived blob| STORE
    STORE --> BRIDGE --> DISK
    DISK -->|hit: derived data only| STORE
    BRAIN -->|trimToFraction / clearSoftCaches<br/>under pressure| REG
    REG --> METRICS
    METRICS -->|hit rate, bytes, evictions| BRAIN
```

Flow notes:

1. **Lookup** — requesters go through `CacheRegistry`; each registered
   cache implements `Trimable` so it can be shrunk on demand.
2. **Weighing** — `WeightedCache` bounds memory by bytes (via
   `Weigher`), not entry count, so one huge entry cannot crowd out the
   budget unnoticed. `SegmentedCache` separates hot/cold segments;
   `DedupCache` collapses duplicate in-flight work.
3. **Spill** — cold *derived* blobs (recomputable from world state) may
   move to `ChronicStore` and across `ChronicStoreDiskBridge` into
   `ChronicDisk`, keyed by `CacheKey` and checked by
   `DerivedDataGuard`. Anything that is not derived data never reaches
   disk through this path.
4. **Pressure response** — when ChronicBrain escalates, it calls the
   trimmer interface; the registry trims every cache to a fraction or
   clears soft caches, cheapest first. When pressure falls, budgets
   are restored gradually rather than all at once.
5. **Feedback** — `CacheMetrics` (hits, bytes, evictions) feed back
   into the brain's next sample, closing the loop in §2.

## 4. ChronicX: the five stages

ChronicX is the terrain renderer in this tree, with vanilla fallback
per layer. Default mode is `suppress` from ChronicExtra config;
override with `-Dvexor.chronicx.mode=off|observe|suppress`.
Standalone Sodium is declared incompatible. A frame (and each section
rebuild) passes through five stages:

```mermaid
flowchart LR
    S1[1. Visibility<br/>Frustum, SectionGraph,<br/>SectionConnectivity, QuadSorter]
    S2[2. Snapshot / pipeline<br/>SectionSnapshotExtractor,<br/>MeshPipeline, WorldProbe]
    S3[3. Meshing<br/>SectionMesher, ModelMesher,<br/>FluidMesher, FaceLighting]
    S4[4. GPU upload<br/>BufferArena, UploadQueue,<br/>DrawBatch]
    S5[5. Draw / sink<br/>GlTerrainSink, TerrainSink,<br/>FrameParams]
    VANILLA[Vanilla renderer<br/>per-layer fallback]

    S1 --> S2 --> S3 --> S4 --> S5
    S2 -.->|missing neighbour /<br/>unsupported layer| VANILLA
    S3 -.->|mesh failure| VANILLA
    S5 -.->|layer not suppressed| VANILLA
```

1. **Visibility** (`chronicx/visibility`) — frustum culling and the
   section connectivity graph decide which sections are reachable and
   visible; translucent quads are sorted here (`QuadSorter`).
2. **Snapshot / pipeline** (`chronicx/pipeline`) — visible sections are
   snapshotted off the render thread (`SectionSnapshotExtractor`,
   `WorldProbe`); `MeshPipeline` schedules rebuilds and applies
   `MissingNeighbourPolicy` when a neighbour section is absent.
3. **Meshing** (`chronicx/meshing`) — `SectionMesher` / `ModelMesher` /
   `FluidMesher` turn voxel snapshots into quads per `RenderLayer`,
   with `FaceLighting` and deterministic variant selection. FRAPI
   plugins (`com.arzh.chronicx.frapi`, Lane C bridge) can emit custom
   quads into this stage.
4. **GPU upload** (`chronicx/gpu`) — finished meshes are packed into
   `BufferArena` allocations and queued on the `UploadQueue`, batched
   as `DrawBatch`es so uploads stay bounded per frame.
5. **Draw / sink** (`chronicx/sink`, `chronicx/host`) — `GlTerrainSink`
   issues the draws for suppressed layers under `FrameParams`; any
   layer ChronicX does not suppress, or any stage failure, falls back
   to the vanilla renderer for that layer only — never a black screen.

Host integration (`chronicx/host`, NeoForge `chronicx/host` adapters)
feeds the visible set from the live `ClientLevel` and applies the
`HostMode` (`off` / `observe` / `suppress`) chosen in ChronicExtra.

## 5. Module table

| Module | Package | Role | Key types |
|---|---|---|---|
| ChronicCore | `com.arzh.vexor.chroniccore` | Shared contracts + suite lifecycle: pressure state machine, metrics, gates, logging | `ChronicSuiteInit`, `PressureStateMachine`, `PressureScore`, `MetricsSnapshot`, `MeshingGate`, `DistanceCap`, `MemoryTrimmer`, `ChronicLog` |
| ChronicCache | `com.arzh.vexor.chroniccache` | Bounded in-memory caches the brain can trim centrally | `CacheRegistry`, `WeightedCache`, `SegmentedCache`, `DedupCache`, `Trimable`, `Weigher`, `CacheMetrics` |
| ChronicLoad | `com.arzh.vexor.chronicload` | Bounded, cancellable loading work with explicit rejection | `BoundedLoadScheduler`, `LoadHandle`, `LoadState`, `PhaseScope`, `LoadRejectedException` |
| ChronicCompact | `com.arzh.vexor.chroniccompact` | Packed primitive structures to cut allocation/GC pressure | `PackedPos`, `PackedFlags`, `IntIntMap`, `IntSet`, `IdInterner`, `SectionStore`, `ScratchBuffers`, `VarintCodec` |
| ChronicStream | `com.arzh.vexor.chronicstream` | Demand-driven streaming with backpressure | `ChronicStream`, `StreamHandle`, `StreamState`, `DemandPriority`, `BackpressureException` |
| ChronicStore | `com.arzh.vexor.chronicstore` | Blob storage layer between memory caches and disk | `ChronicStore`, `BlobHandle`, `ResourceKind`, `ChronicStoreDiskBridge` |
| ChronicDisk | `com.arzh.vexor.chronicdisk` | On-disk cache for derived (recomputable) data only | `ChronicDisk`, `ChronicDiskConfig`, `CacheKey`, `DerivedDataGuard` |
| ChronicBrain | `com.arzh.vexor.chronicbrain` | Automatic memory-pressure manager: sample → score → state → cheapest-first actions, observe-only by default, fail-open | `ChronicBrain`, `PressureSampler`, `MetricsSource`, `HostSignals`, `ActionLadder`, `BrainConfig` |
| ChronicX | `com.arzh.vexor.chronicx` + `com.arzh.chronicx` | Terrain renderer: visibility → snapshot → meshing → GPU upload → draw, vanilla fallback per layer; FRAPI + Lane C bridge, config/GUI | `ChronicXInit`, `MeshPipeline`, `SectionMesher`, `BufferArena`, `GlTerrainSink`, `ChronicConfig` |
| ChronicExtra | `com.arzh.vexor.chronicextra` (+ NeoForge GUI) | Settings GUI/config surface, incl. ChronicX default mode (`suppress`) | `ChronicExtraOptions`, `ChronicExtraScreen` |
| ChronicTick | `com.arzh.vexor.chronictick` | Tick-path optimization (AI/world/core subpackages) | `ChronicTickInit`, `ChronicTickArea` |

Supporting modules outside the Chronic suite (`cullforge`,
`debugmodule`, `dynamicfix`, `leakseal`, `lightforge`, `memoryfix`,
`mindtrim`, `orbmerge`, `overlay`, `quickcraft`, `swiftdraw`,
`taskflow`, `terrainforge`, `ticktrim`, `trimkit`) follow the same
rules: depend on ChronicCore contracts where they need pressure
signals, act through their own interfaces, and fail open. See the
project layout in the [README](../README.md) and per-module licences
under `licenses/`.
