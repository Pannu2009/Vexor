# VEXOR Lane 3 — Renderer Stage 1 Detailed Plan

## Section dirty tracking and rebuild scheduling

**Target:** Minecraft 1.21.1, NeoForge, Java 21, client only  
**Status:** Design plan. No code, no boot test, no performance claim.  
**Parent docs:** [VEXOR-ARCHITECTURE.md](VEXOR-ARCHITECTURE.md) · [VEXOR-ROADMAP.md](VEXOR-ROADMAP.md)  
**Gate:** M5a Renderer Proof

---

## 1. Decision summary

Renderer Stage 1 does **not** replace the vanilla renderer and does **not**
contain an independent mesher.

Vanilla remains responsible for:

- deciding which sections are visible;
- section compilation / meshing;
- block, fluid, model, and block-entity rendering into section buffers;
- translucent sorting;
- GPU buffer ownership and uploads;
- drawing terrain;
- worker execution inside the vanilla section dispatcher.

VEXOR Stage 1 adds one narrow layer in front of vanilla section-dirty
requests:

1. observe section-dirty requests;
2. coalesce repeated requests for the same section during bursts;
3. classify requests by urgency, distance, visibility hint, and age;
4. release requests into vanilla at a paced rate so the vanilla compile queue
   stays shallow and priority is not lost inside a large first-in queue;
5. measure queue age, coalescing, dispatch cost, and vanilla backlog;
6. fail open to plain vanilla behaviour on any doubt, overflow, incompatible
   renderer, or internal error.

The expected gain is deliberately modest and must be proven: fewer redundant
rebuilds during block-update bursts, less queue flooding, and better frame-time
tails on low-end hardware. Vanilla 1.21.1 already has high/low-priority batch
queues and distance-aware compile tasks, so Stage 1 must not pretend priority
scheduling is new. If measurement shows the gain is inside A/A noise, the
feature stays default-off or is removed. Correctness is the product at this
stage; performance is a hypothesis.

### 1.1 Explicit non-goals until the Stage 2 gate

Forbidden in Stage 1:

- independent section mesher;
- independent section store or terrain GPU buffers;
- immutable world/section snapshots for meshing;
- replacement occlusion graph or visibility traversal;
- replacement translucent sorting;
- replacement upload path;
- greedy meshing, face merging, or vertex-format changes;
- changing block/fluid/model rendering semantics;
- forcing synchronous rebuilds that vanilla/user settings did not request;
- dropping a dirty request because a section looks unimportant;
- holding compiled meshes or vanilla compile tasks in a VEXOR queue.

Stage 2 work starts only after the gate in section 18 passes.

---

## 2. Vanilla baseline to verify in the implementation spike

The plan is written against the 1.21.1 client structure at the level of public
class/method names. Exact private behaviour must be re-verified against the
pinned NeoForge/Mojang mappings before any mixin is written. No vanilla code is
copied into VEXOR; hooks call the original vanilla entry point.

Relevant vanilla pieces:

| Piece | Role in Stage 1 |
|---|---|
| `LevelRenderer` | Owns the view area and section dispatcher; sweeps visible dirty sections for compilation; receives section-dirty requests and neighbour expansion requests. |
| `ViewArea` | Maps section coordinates to the reusable render-section grid. Candidate lowest common dirty ingress point. |
| `SectionRenderDispatcher` | Vanilla compile-task queues, worker execution, upload queue. Public counters such as batch count, upload count, and free buffer count are candidate load signals. |
| `SectionRenderDispatcher.RenderSection` | Reusable section object with dirty/player-changed state and compiled result. Object identity is **not** section identity: grid objects are reused as the view moves. |
| `SectionCompiler` | Vanilla mesher. Untouched in Stage 1. |

Reference pages used for names only:

- NeoForge 1.21.1 `RenderFrameEvent`:
  https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/client/event/RenderFrameEvent.java
- NeoForge 1.21.1 `SectionRenderDispatcher`:
  https://lexxie.dev/neoforge/1.21.1/net/minecraft/client/renderer/chunk/SectionRenderDispatcher.html

### 2.1 Spike questions that must be answered before active mode

1. Which single entry point sees the most section-dirty traffic exactly once:
   `LevelRenderer.setSectionDirty(...)`, `ViewArea.setDirty(...)`, or
   `RenderSection.setDirty(boolean)`?
2. Does neighbour expansion call the chosen entry point once per affected
   section, or does it bypass it?
3. Which dirty sources bypass the chosen entry point entirely (initial section
   reset, compile-task cancellation re-dirty, direct calls from other mods)?
   Bypass is acceptable only if those paths remain fully vanilla-owned.
4. At what point in the frame does vanilla sweep visible dirty sections and
   submit compile tasks, relative to `RenderFrameEvent.Pre` and to the start of
   level rendering? VEXOR dispatch must land before that sweep to affect the
   same frame, or be documented as next-frame.
5. Can the adapter read vanilla backlog counters cheaply and safely on the
   render thread every frame?
6. Is there a safe completion/upload observation point, or must in-flight load
   be estimated from backlog counters and dispatch timestamps?
7. How do the user's Prioritize Chunk Updates modes interact with
   player-changed sections, and how does VEXOR detect the mode without
   overriding it?
8. What happens on view-area reposition, render-distance change, dimension
   change, resource reload, and chunk-section grid reuse, in that order?

Active holding mode does not ship until questions 1–5 and 8 have written
answers in the provenance/implementation notes.

### 2.2 Known limitation: initial compilation

Sections created or reset by the view-area grid start dirty inside vanilla.
That initial-dirty path does not pass through the normal dirty-request entry
point, so Stage 1 ingress control does **not** pace first-time section
compilation during teleport/chunk loading.

Consequences:

- Stage 1 may claim update-burst coalescing and update admission pacing.
- Stage 1 may not claim faster teleport loading.
- Teleport loading must be **no worse** than vanilla at M5a.
- Pacing initial compilation would require admission control inside the
  vanilla visible-section compile sweep or holding vanilla compile tasks.
  Holding compile tasks is rejected: a task may retain a region snapshot,
  go stale, and complicate cancellation. Sweep admission control is a
  separate Stage 1.5 spike, only if a hook can limit admissions without
  reimplementing the sweep or clearing dirty/player-changed state unsafely.

---

## 3. Invariants

These are correctness rules. A performance idea that breaks one is rejected.

1. **No lost dirty.** Every accepted dirty request is eventually dispatched to
   vanilla, flushed to vanilla, or invalidated by a proven lifecycle event
   (level change, full renderer reset, view-area rebuild) where vanilla itself
   re-dirties or discards the section.
2. **Never drop for priority.** Distance, invisibility, and low priority only
   affect order and delay within a bounded maximum wait.
3. **Player-changed is urgent.** A request marked player-changed, or asking
   for main-thread re-render, bypasses coalescing delay.
4. **User settings win.** Prioritize Chunk Updates and graphics options keep
   their vanilla meaning. VEXOR never forces sync or async against them.
5. **Vanilla queue stays shallow.** Once a request is released, vanilla owns
   it. VEXOR keeps release rate low enough that its own ordering still
   matters; it does not dump a large sorted list into vanilla and call that
   scheduling.
6. **Bounded everything.** Registry size, ingress queue, entry pool, metrics,
   and log rate all have hard caps. Overflow fails open to vanilla.
7. **Render thread never blocks.** No lock waits, no I/O, no allocation-heavy
   work, and no unbounded loop on the render thread.
8. **Fail open, all-or-nothing hooks.** If the hook set cannot apply as a
   complete unit, Stage 1 holding mode does not activate. Runtime failure
   flushes pending requests to vanilla, disables the feature, logs once, and
   shows disabled in settings.
9. **Client only.** No Stage 1 class is loaded on a dedicated server.
10. **Clean room.** Implemented from observed vanilla behaviour and public
    mappings. No Sodium or other renderer source is read or copied; structure,
    names, and algorithms are VEXOR's own and recorded in provenance.

---

## 4. Architecture

```text
 block / light / chunk / mod update
              |
              v
   vanilla dirty entry point  <-----------------------------+
              |  (mixin ingress, render thread)             |
              v                                             |
   +-------------------+      bypass / flush                |
   | DirtyIngress      | -----------------------------------+
   | - classify        |                                    |
   | - coalesce        |      dispatch (original call)      |
   +---------+---------+ -----------------------------------+
             | pending entry                                |
             v                                              |
   +-------------------+     +-------------------+          |
   | DirtyRegistry     |<--->| RebuildScheduler  |----------+
   | key -> entry      |     | lanes + ageing    |
   | bounded, pooled   |     | frame budget      |
   +-------------------+     +---------+---------+
                                       |
                          reads load signals only
                                       v
                        vanilla SectionRenderDispatcher
                        (compile queues, workers, uploads)
                                       |
                                       v
                              vanilla SectionCompiler
```

Design split, following the architecture doc's dependency direction:

- **Pure scheduling core** (`render/schedule/`): no Minecraft imports. Section
  keys, entries, lanes, ageing, budgets, coalescing, metrics counters. Fully
  unit-testable with a fake clock and fake sink.
- **Client adapter** (`render/client/` + `mixin/render/`): translates vanilla
  dirty calls, camera state, lifecycle events, config, and backlog counters
  into core calls; dispatches back into the original vanilla entry point.
- **Core services** (`core/`): feature gate, config snapshot, profiler sink,
  watchdog. Stage 1 consumes them; it does not grow its own config system.

Suggested package layout:

```text
com.arzh.vexor.render.schedule
  SectionKey, DirtyReason, DirtyEntry, DirtyRegistry,
  PriorityLane, PriorityPolicy, RebuildScheduler,
  FrameBudget, SchedulerConfig, SchedulerMetrics
com.arzh.vexor.render.client
  Stage1RendererModule, VanillaDirtyAdapter, VanillaLoadProbe,
  CameraSnapshot, LifecycleBridge
com.arzh.vexor.mixin.render
  dirty-ingress mixin, lifecycle mixins (minimal, all-or-nothing)
```

---

## 5. Interfaces (pseudocode)

Original VEXOR interfaces. Signatures are design contracts, not copied code.

```java
// Pure core: no Minecraft types.

enum DirtyReason {
    BLOCK_UPDATE, NEIGHBOUR, LIGHT_UPDATE, CHUNK_LOAD,
    PLAYER_INTERACTION, RELOAD, UNKNOWN
}

enum PriorityLane {
    CRITICAL,      // bypass: player-changed / main-thread / flush
    NEAR_UPDATE,   // near camera, existing mesh is stale
    VISIBLE_UPDATE,// probably visible, existing mesh is stale
    FAR_UPDATE,    // far or visibility unknown
    BACKGROUND     // neighbour-only, far, no urgency signal
}

record DirtyRequest(
    long sectionKey,
    int reasonMask,          // OR of DirtyReason bits, hints only
    boolean playerChanged,
    boolean mainThreadRerender,
    long generation,         // level/view generation at ingress
    long arrivedNanos
) {}

record FrameContext(
    long nowNanos,
    long frameIndex,
    int cameraSectionX, int cameraSectionY, int cameraSectionZ,
    int vanillaBatchBacklog,     // -1 if probe unavailable
    int vanillaUploadBacklog,    // -1 if probe unavailable
    int vanillaFreeBuffers,      // -1 if probe unavailable
    double recentFrameMillisEma,
    boolean prioritizePlayerUpdates // user setting, read-only
) {}

interface VanillaDirtySink {
    // Calls the original vanilla dirty entry point exactly once.
    // Must be invoked on the render thread, reentrancy-guarded.
    void markDirty(long sectionKey, boolean playerChanged);
}

interface DirtyRegistry {
    // Returns true if the request was accepted/coalesced by VEXOR.
    // Returns false if caller must pass through to vanilla immediately
    // (overflow, stale generation, feature off).
    boolean offer(DirtyRequest request);

    int pendingCount();
    void flushAll(VanillaDirtySink sink);       // disable / shutdown / error
    void invalidateGeneration(long generation); // lifecycle reset
}

interface RebuildScheduler {
    // One scheduling pass per frame, render thread, bounded time.
    DispatchReport scheduleFrame(FrameContext frame, VanillaDirtySink sink);

    void onConfig(SchedulerConfig config);
    SchedulerMetrics metrics();
}

record DispatchReport(
    int dispatched, int coalescedPending, int agedPromoted,
    int bypassed, long passNanos, int oldestPendingAgeMillis
) {}
```

Adapter-side contract:

```java
interface VanillaLoadProbe {
    // Cheap render-thread reads; -1 means "unknown", never throws.
    int batchBacklog();
    int uploadBacklog();
    int freeBuffers();
}

interface Stage1Gate {
    boolean observeOnly();
    boolean holdingEnabled();   // false if incompatible renderer present
    GateReason reason();
}
```

Rules for implementers:

- `DirtyReason` is a hint for priority/metrics, never a correctness input.
  The ingress point may not know the true reason; `UNKNOWN` is honest.
- `playerChanged` and `mainThreadRerender` are correctness-adjacent urgency
  signals from vanilla parameters. They are preserved through coalescing
  (logical OR) and passed back on dispatch.
- The sink is the only path back into vanilla. Scheduler code never touches
  Minecraft classes.

---

## 6. Section identity and registry data model

### 6.1 Section key

A section is identified by integer section coordinates `(x, y, z)` plus the
current level/view generation. Render-section object identity is never stored:
grid objects are reused for different coordinates as the view moves.

Pack coordinates into one `long` with VEXOR's own layout:

```text
bits 63..40 : x, 24-bit two's complement  (section range ±8,388,607)
bits 39..16 : z, 24-bit two's complement
bits 15..0  : y, 16-bit two's complement  (section range ±32,767)
```

That covers block coordinates far beyond the world border and any plausible
dimension height. Out-of-range coordinates fail open: the request passes
straight to vanilla and a counter increments. Packing/unpacking is pure,
branch-light, and unit-tested at boundaries.

### 6.2 Registry entry

One entry per pending section. Entries are pooled and reused; the pool is
bounded by the registry cap.

```text
DirtyEntry
  long    key
  long    generation
  long    firstArrivedNanos     // never reset by coalescing: ageing anchor
  long    lastArrivedNanos
  long    deadlineNanos         // firstArrived + lane max wait
  long    sequence              // FIFO tie-break, monotonic
  int     reasonMask            // OR of merged reasons
  int     mergedCount           // capped, for metrics
  int     distanceBucket        // last computed, refreshed on camera move
  byte    lane
  boolean playerChanged         // OR of merged requests
  boolean dispatchedOnce        // true while vanilla may still be compiling
  boolean redirtiedAfterDispatch
```

State machine per section key:

```text
            offer                 scheduleFrame releases
  ABSENT ----------> PENDING --------------------------> DISPATCHED
    ^                  |  ^                                  |
    |                  |  | offer again (coalesce,           | offer again
    |                  |  | keep firstArrived)               v
    |                  |  +--------------------------- PENDING_AGAIN
    |                  |                                     |
    |   invalidate /   |                                     | release after
    +------------------+-------------------------------------+
        flush / dispatch-complete estimate expires
```

Notes:

- `DISPATCHED` entries are kept briefly so a re-dirty during vanilla
  compilation is recognised as `PENDING_AGAIN` instead of a fresh burst.
  A `PENDING_AGAIN` entry is released on a later pass, subject to a small
  per-section minimum re-dispatch interval under load. Releasing it is always
  correctness-safe; vanilla's own dirty flag coalesces further.
- If no completion signal exists, `DISPATCHED` entries expire by time
  (starting hypothesis: 250 ms) and return to `ABSENT`. Expiry never loses a
  request: the dispatch already happened.
- `PENDING` entries are removed only by dispatch, flush, or generation
  invalidation.

### 6.3 Bounds

Registry capacity is derived from render distance and dimension section
height, with margin:

```text
capacity = min(hardCap, (2*renderDistance + 3)^2 * sectionHeightCount)
hardCap starting hypothesis: 32,768 entries
```

At render distance 12 with 24 section layers that is roughly 17k entries
worst case; typical pending counts should be far lower. If `offer` would
exceed capacity, the request passes through to vanilla immediately
(fail-open overflow) and `overflowPassthrough` increments. VEXOR never evicts
a pending entry to make room.

Memory budget: entry pool + map + lane queues must stay inside the global
VEXOR retained budget (≤64 MiB total, caches ≤48 MiB). Stage 1 target is
≤4 MiB retained at the hard cap; measured, not assumed.

### 6.4 Data structures

Start simple, measure, then optimise only with evidence:

- `HashMap<Long, DirtyEntry>` for key → entry (boxed keys are a known cost;
  a primitive open-addressing long map is a later optimisation only if
  profiling shows ingress allocation/GC pressure).
- One FIFO deque per lane holding entry references, with lazy stale checks
  (entry generation/lane/version verified on pop).
- Aged entries are found by scanning lane heads against deadlines, not by
  scanning the whole registry each frame. Because lanes are FIFO by arrival,
  the head is the oldest in that lane; promotion checks are O(lanes).
- Distance refresh: when the camera crosses a section boundary, entries are
  **not** all re-scored. Lane assignment uses distance at ingress plus ageing;
  a bounded re-bucket pass (starting hypothesis: ≤256 entries/frame) walks
  lane heads and moves entries whose distance class changed materially.

No custom concurrent structures: the registry is render-thread confined
(section 10).

---

## 7. Ingress and coalescing

### 7.1 Ingress decision order

On each vanilla dirty request, the adapter decides in this order:

```text
1. Feature off / observe-only / incompatible renderer?
      -> record metrics (observe-only), pass through to vanilla. Done.
2. Reentrancy guard set (VEXOR itself is dispatching/flushing)?
      -> pass through to vanilla. Done.
3. playerChanged OR mainThreadRerender OR user prioritises player updates
   and this request is player-caused?
      -> CRITICAL bypass: dispatch to vanilla immediately, count bypass.
         (Still merge into an existing pending entry's flags first so a
          later scheduled dispatch does not lose the urgency signal;
          if an entry was pending, dispatch it now and remove it.)
4. Generation mismatch (level/view changed since adapter snapshot)?
      -> pass through to vanilla; schedule registry invalidation.
5. Registry full?
      -> pass through to vanilla; count overflow.
6. Otherwise offer to registry:
      - existing entry: merge flags/reasons, keep firstArrived, count coalesce.
      - new entry: classify lane, set deadline, enqueue.
      - return "held": vanilla original is NOT called yet.
```

Holding a request means vanilla's dirty flag is not set until dispatch. That
is the whole mechanism, and the whole risk: section 3 invariant 1 and the
flush paths in section 11 exist because of it.

### 7.2 Coalescing policy

Coalescing is load-adaptive. Holding a request when the system is idle adds
latency for no benefit, so:

- **Idle** (pending below low-water mark and vanilla backlog low): dispatch on
  the next scheduling pass, effectively next frame at the latest. Repeated
  requests inside that frame still merge.
- **Burst** (many arrivals in one frame, or backlog above high-water mark):
  pacing engages; far/background entries may wait up to their lane coalesce
  window so repeated updates merge into one rebuild.
- **Overload** (backlog still growing, frame time over target): strict budget;
  only critical, near, and aged entries release until backlog falls.

Starting-hypothesis windows (maximum hold, not mandatory delay; tune only
from benchmark data):

| Lane | Coalesce window | Max wait (deadline) |
|---|---:|---:|
| CRITICAL | 0 (bypass) | 0 |
| NEAR_UPDATE | 0–1 frame | 100 ms |
| VISIBLE_UPDATE | up to 16 ms | 250 ms |
| FAR_UPDATE | up to 100 ms | 2,000 ms |
| BACKGROUND | up to 250 ms | 5,000 ms |

A section dirtied repeatedly (fluid flow, redstone clock, piston machine)
merges into one pending entry; `mergedCount` proves the saving in metrics.
There is no per-section "ignore updates for X ms" after dispatch beyond the
small re-dispatch interval in section 6.2, and that interval is zero for
player-changed requests.

### 7.3 Neighbour requests

Block changes near a section border dirty neighbouring sections because face
culling, ambient occlusion, and light cross the border. Vanilla neighbour
expansion must remain vanilla's decision:

- Preferred: intercept at the single-section entry point so each neighbour
  request coalesces and prioritises independently. A neighbour-only far
  section can wait; the changed section itself cannot.
- VEXOR does not compute its own neighbour set in Stage 1. If the spike shows
  neighbour expansion bypasses the chosen ingress point, that traffic stays
  vanilla-owned and metrics report the observed fraction honestly.

---

## 8. Priority policy

### 8.1 Lane assignment

Inputs, in order of strength:

1. `playerChanged` / main-thread flag → CRITICAL bypass.
2. Distance from camera section: squared horizontal distance plus half-weight
   vertical distance, in section units.
3. Visibility hint: last-known visible set if the adapter can read it cheaply,
   otherwise `UNKNOWN`. Unknown is neutral, never treated as invisible.
   Stage 1 does no occlusion work of its own; culling is a separate lane.
4. Reason hint: direct block update outranks neighbour-only; light-only
   updates rank below block updates at equal distance.
5. Age: handled by deadlines/ageing, not by initial lane.

Starting-hypothesis distance classes (section units, tune by benchmark):

```text
NEAR_UPDATE     distance <= 3 sections, or player-adjacent
VISIBLE_UPDATE  distance <= renderDistance/2, or visibility hint = visible
FAR_UPDATE      everything else with a direct reason
BACKGROUND      neighbour-only and distance > renderDistance/2
```

Within a lane: oldest deadline first, then smaller distance bucket, then FIFO
sequence. This is deterministic and explainable in diagnostics, which matters
more at Stage 1 than a finely tuned score function.

### 8.2 Ageing and starvation bound

Every entry has a deadline (section 7.2). Each scheduling pass first promotes
expired lane heads into an aged set ordered by deadline; aged entries dispatch
before non-aged entries of any lane except CRITICAL bypass (which never
queues). Result: maximum wait is bounded by lane deadline plus one frame
budget spill, even if the player keeps generating near updates. The bound is
a unit-test property, not a hope.

Camera movement does not reset `firstArrivedNanos`. A section the player runs
away from still dispatches by its deadline; setting vanilla's dirty flag for a
far section is harmless because vanilla only compiles visible sections.

### 8.3 What priority cannot do

- It cannot preempt a vanilla compile task already running.
- It cannot reorder tasks already released into vanilla queues. Hence the
  shallow-queue rule: release few, release often.
- It cannot make an invisible section compile sooner in any useful sense;
  vanilla's visibility sweep decides that. Far-lane delay therefore costs
  nothing visually in most cases, which is exactly why it is safe to pace.

---

## 9. Rebuild scheduling and frame budgets

### 9.1 Scheduling pass

One pass per frame on the render thread, placed before vanilla's visible
dirty-section sweep if the spike confirms a safe point (candidate:
`RenderFrameEvent.Pre` handler or a head injection into level rendering).
If only a post-sweep point is safe, dispatch affects the next frame and the
added latency is measured and documented, not hidden.

Pseudocode:

```text
scheduleFrame(frame, sink):
    start = now()
    drainIngressQueue()              // off-thread arrivals, bounded count
    promoteAged(frame.now)           // deadline-expired lane heads
    budget = computeBudget(frame)    // section 9.2
    released = 0
    while released < budget.maxDispatch
          and now() - start < budget.maxPassNanos
          and vanillaBacklogAllows(frame, released):
        entry = pollBest()           // aged, then lanes in order
        if entry == null: break
        if entry stale (generation/lane/version): continue
        sink.markDirty(entry.key, entry.playerChanged)   // reentrancy-guarded
        markDispatched(entry)
        released++
    recordMetrics(pass time, released, oldest pending age, backlog)
```

Hard rules:

- The pass has both a count cap and a time cap; whichever hits first stops it.
- At least one aged entry dispatches per pass if any exists and the feature
  is on, even under overload, so the starvation bound holds.
- Exceptions inside the pass trigger fail-open: flush all pending to vanilla,
  disable holding mode, log once.

### 9.2 Budget computation

Budget adapts to frame pressure and vanilla backlog. Starting hypotheses for
the low-end target (2-core class, 3.6 GiB usable RAM), to be replaced by
measured values:

| Signal | Starting hypothesis |
|---|---|
| Dispatch pass time cap | clamp(2% of recent frame EMA, 0.10 ms, 0.75 ms) |
| Max dispatches/frame, idle | 16 |
| Max dispatches/frame, burst | 8 |
| Max dispatches/frame, overload | 2 (+ aged guarantee) |
| Vanilla batch backlog target | ≤ 2× vanilla worker count; pause non-aged release above it |
| Upload backlog | if growing across frames, halve release rate |
| Free buffers = 0 | release only CRITICAL/aged until buffers recover |

Rationale: dispatch itself (setting a dirty flag) is cheap; the real cost is
the compile work it admits. The budget therefore paces **admission**, using
vanilla backlog as the feedback signal. On a 2-core machine the vanilla
dispatcher effectively has very few workers; flooding its queue with far
sections delays near sections behind work that cannot be reordered. Keeping
admitted-but-unfinished work near worker count preserves VEXOR's ordering
where it matters.

Worker count is read from hardware detection/config, not by changing vanilla
thread pools. Stage 1 does not resize, replace, or add builder threads.
"1 builder thread on 2 cores" is achieved by admission pacing, not by
reconfiguring vanilla executors, unless the spike finds a supported vanilla
knob and benchmarking proves a gain.

### 9.3 Upload budget

Vanilla owns uploads (`uploadAllPendingUploads` and the upload queue).
Stage 1 does **not** hold completed uploads:

- holding uploads retains GPU-bound buffers and stale meshes;
- upload order interacts with translucent correctness;
- the safe lever is pacing dispatch, which paces future uploads indirectly.

Upload backlog is a measured feedback signal (section 9.2) and a benchmark
metric. A direct upload gate is out of scope unless a later spike proves a
hook that can defer an upload without retaining resources beyond one frame,
and M5a data shows uploads, not compiles, dominate the frame tail.

### 9.4 Synchronous rebuilds

If vanilla/user settings cause a player-changed section to rebuild
synchronously on the render thread, VEXOR neither prevents nor forces it.
CRITICAL bypass preserves that path exactly. Frame spikes from synchronous
rebuilds are measured and attributed honestly; they are not Stage 1's to fix
by overriding the user's setting.

---

## 10. Threading contract

| Actor | Thread | May do | May never do |
|---|---|---|---|
| Dirty ingress hook | Render thread (expected) | Classify, offer to registry, bypass to vanilla | Block, allocate heavily, log per request |
| Scheduling pass | Render thread | Poll lanes, dispatch via sink, read backlog counters | Wait on workers, touch GPU, scan whole registry |
| Off-thread dirty caller (if any mod does this) | Unknown | Enqueue a packed request into bounded ingress queue | Touch registry or vanilla renderer state |
| Vanilla compile workers | Vanilla pool | Vanilla meshing only | Call VEXOR code |
| Config change | Client thread | Swap immutable config snapshot; request flush if disabling | Mutate registry directly |

- Registry, lanes, and entry pool are render-thread confined. No locks.
- The ingress queue for off-thread arrivals is a bounded concurrent queue of
  packed primitives/records, drained with a per-frame cap. Overflow passes
  through to vanilla if the caller thread can safely do so, otherwise counts
  and drops the **VEXOR record only** after calling vanilla — never drops the
  dirty itself. If neither is safe, holding mode disables itself: an
  unexpected threading model is a fail-open condition.
- The spike must confirm which threads actually call the ingress point in
  vanilla and in ATM10 Lite. Design assumes render thread; evidence decides.

---

## 11. Lifecycle, invalidation, and flush paths

| Event | Action |
|---|---|
| Feature disabled in settings | Flush all pending to vanilla (reentrancy-guarded), then pass-through mode. |
| Kill switch in `early.properties` | Mixins not applied; pure vanilla. |
| Incompatible renderer detected (e.g. Sodium present) | Holding mode never activates; settings shows reason; no fake provides. |
| Level/dimension change | Generation increments; pending entries invalidated without dispatch (vanilla rebuilds renderer state for the new level); metrics count invalidations. |
| View-area rebuild / render-distance change / graphics mode change | Same as level change: invalidate generation; vanilla re-dirties sections itself. |
| Resource reload (F3+T), chunk reload (F3+A) | Flush or invalidate per spike findings; default is flush-then-invalidate so nothing is held across a reload. |
| World exit / client shutdown | Flush best-effort, clear registry, return entries to pool, unregister hooks. No retained level/renderer references. |
| Internal exception / watchdog trip | Flush all, disable holding, log once with reason code, settings shows disabled. |
| Registry overflow | Per-request pass-through; feature stays on; counter + rate-limited log. |

Generation invalidation is the only path that discards pending entries
without dispatch, and only where vanilla demonstrably discards or re-dirties
the corresponding sections. If the spike cannot prove that for an event, the
event uses flush instead. Flush is always safe; it merely gives vanilla a
burst it would have received anyway.

Reentrancy guard: a render-thread boolean set while VEXOR calls the sink.
Ingress seeing the guard passes through immediately. The guard is reset in a
`finally` path; a stuck guard is a watchdog failure.

---

## 12. Configuration

Two layers only, per architecture: `early.properties` kill switch plus
NeoForge client TOML. Bad values fall back to safe defaults with a log line,
never a crash.

| Setting | Default (hypothesis) | Notes |
|---|---|---|
| `render.stage1.enabled` | on, kill switch | Master feature gate. |
| `render.stage1.mode` | `holding` after M5a; `observe` before | Observe mode records metrics, holds nothing. |
| `render.stage1.maxDispatchPerFrame` | 16 | Expert setting; clamped 1–64. |
| `render.stage1.passBudgetMicros` | 750 | Expert setting; clamped 50–2000. |
| `render.stage1.farCoalesceMillis` | 100 | Expert setting; clamped 0–500. |
| `render.stage1.backlogTargetMultiplier` | 2 | × vanilla worker count. |

Presets (INFERNO/EMBER/OVERLORD) may tune dispatch/budget values but may not
change correctness semantics: deadlines, bypass rules, and fail-open behaviour
are not preset-adjustable. Settings UI uses plain words ("Chunk update
pacing") beside any branded name, per architecture identity rules.

Rollout order: observe mode ships first and is the default until M5a data
exists. Holding mode becomes default only after the gate passes on the
low-end target and ATM10 Lite.

---

## 13. Compatibility

- **Sodium / other renderer replacements:** Stage 1 holding auto-disables.
  Two schedulers fighting over one dirty path is a correctness risk with no
  upside. Detection is by mod presence/declared incompatibility, recorded
  with a reason code; VEXOR declares no fake `provides`.
- **Iris/shaders:** no shader support claim in v1. If a shader mod is present
  without a renderer replacement, Stage 1 still only paces dirty requests;
  visual correctness scenes must pass before it is called compatible.
- **Create and other content mods:** they dirty sections through vanilla
  paths; Stage 1 must be transparent to them. Contraption movement is a
  required correctness scene because it generates sustained dirty traffic.
- **Mods calling render-section dirty directly:** bypass VEXOR, remain
  vanilla-owned. Metrics report bypass fraction where observable; a high
  bypass fraction in a supported pack is a design-review trigger, not a
  reason to add deeper hooks silently.
- **Dedicated server:** no classes loaded, no mixins applied, boot test in CI.

Mixin discipline: one mixin config for the render module; ingress + lifecycle
hooks are all-or-nothing; core/render mixins fail loud at startup if targets
do not match (unless the kill switch or a declared incompatible renderer
disabled the set cleanly). Runtime errors after startup fail open per
section 11. These two rules are complementary: never half-apply, never
half-hold.

---

## 14. Metrics and diagnostics

Counters (monotonic, snapshot for FPS Box / benchmark export):

```text
dirtyReceived, dirtyCoalesced, dirtyBypassedCritical,
dirtyDispatched, dirtyFlushed, dirtyInvalidated, dirtyOverflowPassthrough,
pendingNow, pendingPeak, oldestPendingAgeMillis,
dispatchPassNanosP50/P95 (bucketed), dispatchesPerFrame,
vanillaBatchBacklog, vanillaUploadBacklog, vanillaFreeBuffers,
agedPromotions, redirtiedAfterDispatch, failOpenEvents
```

Rules:

- No per-section logging. Rate-limited summary log at most once per minute
  in debug mode; counters always available to the overlay/benchmark harness.
- Metrics overhead is part of the budget: counter increments and bucketed
  histograms only; no string building on hot paths.
- FPS Box shows real numbers only: pending sections, oldest wait, backlog.
  No derived "performance score".
- Benchmark export includes mode (off/observe/holding), config snapshot hash,
  and fail-open count. A run with a fail-open event is invalid for perf
  claims.

---

## 15. Implementation phases

Each phase is independently disableable and reviewed before the next.
Spec → implement → review → test → compat → benchmark, per roadmap.

### S1.0 — Mapping spike (no behaviour)

- Answer section 2.1 questions against pinned 1.21.1 mappings.
- Choose the single ingress point; write the decision + evidence in
  provenance notes.
- Confirm scheduling-pass placement relative to vanilla's compile sweep.
- Confirm backlog counter readability and cost.
- **Exit:** written hook table; no mixin merged without it.

### S1.1 — Observe-only registry

- Pure scheduling core + unit tests.
- Ingress hook records requests, classifies, counts coalescing that *would*
  have happened, passes everything through immediately.
- Lifecycle/generation tracking; metrics in overlay/debug export.
- **Exit:** observe mode causes no visual change and no measurable frame
  regression in A/A testing; dirty-source census recorded for vanilla and
  ATM10 Lite scenes.

### S1.2 — Holding for far/background only

- Hold and pace FAR_UPDATE/BACKGROUND; near/visible still pass through.
- Flush/invalidate/fail-open paths live and tested.
- **Exit:** correctness scenes pass; queue-age deadlines honoured; no
  invisible sections; teleport no worse.

### S1.3 — Full lanes, ageing, adaptive budget

- NEAR/VISIBLE holding under burst only; idle remains next-frame dispatch.
- Backlog feedback, overload mode, aged guarantee.
- **Exit:** burst scenes (explosion, piston array, fluid flow) show reduced
  redundant rebuilds or better p95/p99, or the feature is re-scoped.

### S1.4 — Tuning and pack validation

- Tune defaults from benchmark data on the low-end target.
- ATM10 Lite correctness + Create/fluids/glass/leaves scenes.
- Holding becomes default only here, after M5a.
- **Exit:** M5a gate decision recorded with data.

Forbidden parallel work: no Stage 2 mesher/snapshot/store code during
S1.0–S1.4, even "just scaffolding". The gate decides first.

---

## 16. Testing

### 16.1 Unit and property tests (pure core)

- Key pack/unpack round-trip including negative and boundary coordinates;
  out-of-range fails open.
- Coalescing: N offers for one key → one dispatch; flags/reasons merged;
  `firstArrived` preserved.
- No-lost-dirty property: random offer/flush/invalidate/dispatch sequences;
  every accepted request is dispatched, flushed, or generation-invalidated.
- Starvation bound: continuous near traffic cannot delay a background entry
  past deadline + one pass.
- Overflow: registry at capacity → pass-through, no eviction, counter moves.
- Budget: pass respects count cap, time cap (fake clock), and aged guarantee.
- Re-dispatch: dirty during DISPATCHED → exactly one later dispatch;
  player-changed re-dirty bypasses interval.
- Config clamping: out-of-range values become safe defaults.

### 16.2 Integration / golden scenes (in game, screenshot + counters)

- Place/break blocks at section centre, face, edge, and corner (neighbour
  dirty correctness).
- Piston array, redstone clock, flowing water/lava, falling sand.
- Leaves, glass/translucent blocks, light-source place/remove in a cave.
- Explosion burst; TNT chain.
- Teleport to ungenerated and generated areas; chunk loading while moving.
- Dimension change, render-distance change, graphics mode change.
- F3+T resource reload, F3+A chunk reload, window resize.
- Prioritize Chunk Updates in each mode; block breaking must feel vanilla.
- Create contraption movement (ATM10 Lite profile).
- Disable feature mid-burst: pending flushes, no stale sections remain.
- Sodium present: holding auto-disabled with reason, game correct.

### 16.3 Soak and leak checks

- 30-minute mixed play: pending returns to near zero when idle; registry and
  pool sizes stable; no retained level/renderer after world exit/rejoin
  cycles; heap and swap inside global budgets.

---

## 17. Benchmark plan and M5a gate

Method follows the benchmark suite rules: correctness gate before any perf
claim, 5 valid reps, frame time primary, A/A noise established first,
broken-render baseline = `INVALID_BASELINE`.

Scenes: idle village, block-update burst, piston/redstone machine, fluid
flow, teleport load, fast flight chunk loading, ATM10 Lite base.

Modes compared: vanilla (VEXOR off), observe, holding. Same world, seed,
settings, render distance, heap (`-Xmx1536m` low-end profile).

Recorded per rep: frame p50/p95/p99, 1% low, dispatch pass time, coalesced
count, redundant rebuild estimate, oldest pending age, vanilla backlog
samples, time-to-visually-complete after teleport, screenshot correctness.

**Gate M5a passes only if all hold:**

1. Zero invisible/stale sections in every correctness scene, vanilla and
   ATM10 Lite; fluids/glass/leaves/Create correct.
2. Frame p95/p99 not regressed beyond A/A noise in any scene; burst scene
   shows a real improvement or holding stays default-off with the data
   recorded.
3. Teleport time-to-complete no worse than vanilla beyond noise.
4. Oldest pending age respects deadlines in instrumentation; no fail-open
   events during valid reps.
5. Observe mode overhead inside noise; holding overhead accounted in pass
   metrics.
6. Dedicated server boots; removing VEXOR harms no world.

Failure handling per roadmap kill/pivot: renderer correctness fails twice,
or the design starts needing copied structure → re-scope to a companion
optimizer beside Sodium. Decide at the gate, not after months.

---

## 18. Gate to Stage 2 (independent mesher)

Stage 2 design work may begin only when **all** are true:

1. M5a passed with recorded data (section 17).
2. Trusted baseline exists (M1): repeatable ±5%, vanilla + Majium Build 42
   baselines stored with hashes; no `INVALID_BASELINE` scenes in use.
3. Stage 1 hook table and dirty-source census are written and reviewed;
   bypass fraction in supported packs is understood.
4. Stage 2 has its own approved design: immutable snapshots + halo, section
   store, per-section vanilla fallback with reason codes, conservative
   connectivity, translucent handling, no greedy meshing in v1.
5. Clean-room provenance is current: no renderer source consulted, decisions
   recorded, licence register updated.
6. Ajay + project lead explicitly approve starting Stage 2.

Until then: no mesher, no section store, no snapshots, no GPU buffer work.
Stage 1 success does not auto-authorise Stage 2.

---

## 19. Risks and open decisions

| Risk | Mitigation in this plan |
|---|---|
| Held dirty request lost on an unhandled lifecycle path → stale/invisible section | Invariant 1, flush-by-default, generation invalidation only where proven, no-lost-dirty property test, mid-burst disable scene |
| Vanilla already schedules well; gain inside noise | Observe-first, honest A/A gate, default-off or removal is an accepted outcome |
| Ingress point misses major dirty sources | S1.0 census; bypass stays vanilla-owned; high bypass triggers design review, not deeper hooks by default |
| Added latency for near updates feels worse | CRITICAL bypass, idle next-frame dispatch, near deadline 100 ms, Prioritize Chunk Updates respected |
| Backlog counters unavailable or costly | Probe returns unknown; scheduler falls back to count/time budgets only; S1.0 verifies |
| Other mods dirty from off-render threads | Bounded ingress queue; unexpected threading model fails open |
| Registry memory on high render distance | Capacity formula + hard cap + overflow pass-through; retained measured against global budget |
| Mixin conflict with pack mods | All-or-nothing hook set, fail loud on target mismatch, auto-disable beside renderer replacements |
| Tuning defaults become folklore | Every default labelled hypothesis; changed only with benchmark data attached |

Open decisions for review (ChatGPT lead / Claude reviewer / Ajay):

1. Ingress point choice after S1.0 census.
2. Whether observe mode ships in the first public alpha or stays dev-only.
3. Deadline values: visual-latency tolerance vs coalescing gain.
4. Whether Stage 1.5 sweep admission control is worth its compat risk for
   teleport pacing, or initial-load pacing waits for Stage 2.
5. Expert settings exposure in GUI vs config-file only.

---

## 20. Acceptance checklist for implementers

- [ ] S1.0 hook table written; single ingress point chosen with evidence.
- [ ] Pure core has no Minecraft imports; unit/property tests green.
- [ ] Observe mode: no holding, no visual change, overhead inside noise.
- [ ] Holding: no-lost-dirty, deadlines, bypass, overflow, flush proven.
- [ ] Fail-open paths tested: disable mid-burst, exception injection,
      incompatible renderer, registry overflow.
- [ ] Correctness scenes pass vanilla + ATM10 Lite.
- [ ] Benchmark reps recorded; M5a decision written with data.
- [ ] No Stage 2 code exists before the section 18 gate.
- [ ] Provenance/licence register updated; no copied code or structure.
- [ ] Runtime not claimed tested until Ajay boots the exact jar SHA.
