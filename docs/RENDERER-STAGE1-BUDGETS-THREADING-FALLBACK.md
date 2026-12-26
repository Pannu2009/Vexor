# VEXOR — Renderer Stage 1: Work Budgets, Threading, Vanilla Fallback, Failure Recovery

Lane 4 · Phase 5 (Roadmap) · NeoForge 1.21.1 · Java 21 · Client only
Status: **spec, not implemented, not measured.** Every number below is a starting
budget to be proven or corrected by the benchmark gate (M5a), not a result.

Low-end reference machine (the design target, not an afterthought):
Acer Aspire A115-31 class — **2 cores, 3.6 GiB usable RAM, integrated GPU sharing
system RAM, heap `-Xmx1536m`, constantly close to swap.** If a budget only works
on a desktop, it is wrong here.

---

## 0. What Stage 1 is, and is not

Stage 1 is **scheduling only**. Vanilla still meshes, vanilla still owns section
storage, vertex buffers, and GL upload.

Stage 1 owns exactly four things:

1. **Dirty-section coalescing** — many dirty marks for one section become one rebuild.
2. **Rebuild priority + ageing** — near/visible/urgent sections rebuild before far ones,
   and nothing waits forever.
3. **Frame/upload budgets** — bounded dispatch and bounded upload work per frame.
4. **Diagnostics** — counters that prove 1–3 and catch regressions.

Stage 1 explicitly does **not** do (Stage 2 / later, or never):

- No own mesher, no section snapshots, no halo copies, no own section store.
- No greedy meshing, no connectivity culling, no translucent re-sorting.
- No new framebuffers, no extra render passes, no shader anything.
- No visual change of any kind. Same pixels as vanilla is the acceptance bar.

Consequence that drives the whole design: **because vanilla does the real work,
fallback is cheap and total.** Turning Stage 1 off mid-session must be a
pass-through flag plus a drain, never a world reload. If a proposed hook makes
that untrue, the hook is rejected.

---

## 1. Hard invariants

These are correctness rules. A budget may bend; an invariant may not.

| # | Invariant |
|---|---|
| I1 | **No lost dirty section.** Every accepted dirty mark ends in exactly one of: dispatched to vanilla, still pending, or handed back to vanilla on fallback. Audit counter must always balance: `accepted = dispatched + pending + handedToVanilla` (coalesced duplicates counted separately, never as accepted). |
| I2 | **No section is ever left dirty-but-unscheduled** after fallback, shutdown, dimension change, or resource reload. |
| I3 | **Render thread never blocks on VEXOR.** No lock waits, no future waits, no queue-full waits on the render/main thread. Every VEXOR call on that thread is bounded-time and non-blocking. |
| I4 | **Workers never touch live game objects.** Stage 1 spawns no meshing work of its own; it only decides *when* vanilla work is dispatched. |
| I5 | **Bounded everything.** Every queue, registry, and counter structure has a stated cap and a stated overflow behaviour. Overflow degrades to vanilla, never to growth. |
| I6 | **Fail-open.** Doubt, unknown dirty reason, unknown mod interaction, any exception in VEXOR scheduling → that section (or the whole subsystem) goes the vanilla path. A hole in the world is never an acceptable failure mode. |
| I7 | **Progress guarantee.** At least one pending rebuild is dispatched and at least one completed upload is allowed per frame, even if budgets are exhausted, *if* work is waiting. Budgets throttle; they never freeze the world. |
| I8 | **No fake numbers.** If a quantity (e.g. upload bytes) is not actually observable at the chosen hook, budget on an observable proxy (count + time) and say so in diagnostics. Never display an estimate as a measurement. |

---

## 2. Threading model (2 cores)

### 2.1 Who is already running

On the reference machine in single-player, the CPU is already oversubscribed
before VEXOR does anything:

```text
Core A ── main / render thread ── frame loop, GL calls, upload, input, GUI
Core B ── integrated server thread ── tick, entities, lighting, chunk gen/load
   └──── vanilla chunk-compile worker(s) ── section meshing (CPU-heavy, bursty)
   └──── GC, OS, audio, driver ── everything else
```

There is no spare core. Every millisecond a chunk builder runs is taken from
either the frame or the server tick. That is why Stage 1's main lever is not
"more parallelism" but **less, better-ordered, better-spaced work**: coalesce
duplicates away, do near work first, and don't let a burst of far rebuilds
starve the frame that has to display them.

### 2.2 Stage 1 thread rules

| Rule | Detail |
|---|---|
| **No new threads in Stage 1.** | Scheduling decisions run on the render thread inside a small time slice (§3). Meshing runs on vanilla's existing worker(s). Stage 1 adds zero thread stacks to a 3.6 GiB machine. |
| **In-flight cap = 1 on 2 cores.** | Stage 1 gates *dispatch* with a permit count, so at most **1 vanilla section compile is in flight** at a time on the reference machine. Vanilla's pool may contain more threads; they stay parked. We cap work, we do not replace vanilla's executor (replacing it is a bigger, riskier hook for no Stage 1 gain). |
| **Worker cap formula (all machines)** | `maxInFlight = clamp(cores - 2, 1, 4)`, further capped by config. 2 cores → 1. 4 cores → 2. 8+ cores → 4. Rationale: always leave headroom for render + server; meshing is throughput work, not latency work. (This corrects the architecture sketch `min(2, cores/4)`, which yields 0 on 2 cores; the floor of 1 is the point.) |
| **Single-owner registry.** | The dirty registry and priority buckets are owned by the render thread. Only it mutates them. No locks on the hot path because there is no second writer. |
| **Off-thread dirty marks** | If a dirty mark ever arrives off the render thread (modded callers do this), it goes into a bounded MPSC ring (§4) and is drained on the render thread, max N per frame. The caller never blocks; if the ring is full, the mark bypasses VEXOR and goes straight to vanilla (I6) and a counter increments. |
| **Completions** | Vanilla compile completion is observed the way vanilla already surfaces it (completed task polled on the render thread). Stage 1 adds no callbacks into worker threads and holds no lock a worker could contend. |
| **Thread priority** | Do not set Java thread priorities on vanilla threads. It is a hint the OS may ignore, it affects threads we do not own, and on 2 cores the in-flight cap already does the real work. |
| **Integrated-server pressure** | When server MSPT is high (sustained > 40 ms) or frame p95 is over target, non-urgent dispatch pauses (§3.4). On 2 cores, chunk meshing and the server tick are the same resource; pretending otherwise just moves the stutter. |

### 2.3 What is *not* parallelised, on purpose

- **Culling checks** stay synchronous and staggered on the render thread
  (per architecture: "sync staggered culling" on 2 cores).
- **Recipe matching / other VEXOR workers** share the same global worker
  budget: on 2 cores the whole mod gets **1 background worker slot total**,
  and renderer dispatch has first claim on it while sections are pending.
  Two subsystems each assuming "just one little thread" is how a 2-core
  machine ends up with six.
- **Sorting** is never done per frame over the whole pending set (§3.3).

---

## 3. Work budgets

Budgets are **deadline-aware**: each frame, Stage 1 gets a small slice and
checks elapsed time between units of work. A unit is never started if the
slice is already spent (except the I7 progress unit).

Frame targets: 60 FPS = 16.7 ms, 30 FPS = 33.3 ms. The reference machine will
often live at 30–45 FPS in a large pack; budgets must degrade gracefully
there, not assume 16.7 ms.

### 3.1 Per-frame budget table (gameplay, steady state)

| Work | Budget (starting values) | Notes |
|---|---|---|
| Dirty intake + coalescing | ≤ 0.05 ms, ≤ 512 marks drained/frame | O(1) per mark (hash/bucket insert). Excess stays in ring for next frame; urgent marks jump the drain order. |
| Scheduling decision (pick next dispatch) | ≤ 0.05 ms | Bucket pop, not a sort (§3.3). |
| Ageing sweep | ≤ 0.05 ms, ≤ 128 entries/frame, amortised | Promotes starved entries one bucket at a time. Never a full scan in one frame. |
| Dispatch to vanilla | ≤ in-flight cap (§2.2); dispatch itself is a hand-off, not the compile | Compile cost is vanilla's, on the worker, bounded by the cap. |
| Upload (render thread, GL) | **≤ 1.5 ms AND ≤ 4 sections AND ≤ 2 MiB** per frame, whichever hits first; I7 allows 1 section past the cap | The binding constraint on integrated GPU: upload steals both render-thread time and shared memory bandwidth. See §3.2 for byte observability. |
| Diagnostics/counters | ≤ 0.02 ms | Plain long counters, snapshot at most 4×/s for overlay. No string building per frame. |
| **Total VEXOR Stage 1 render-thread cost** | **≤ 0.25 ms p95, ≤ 0.5 ms worst frame** (excluding vanilla upload time itself, which is budgeted above) | ≈1.5% of a 60 FPS frame. If we cannot schedule inside this, the scheduler is the problem it was built to solve. |

### 3.2 Upload budget details

- Three simultaneous caps — **time, count, bytes** — because each catches a
  failure the others miss: many tiny sections (count), one huge modded section
  (bytes), slow driver path (time).
- **Byte observability caveat (I8):** if the 1.21.1 hook point chosen in
  implementation does not expose actual upload size, the byte cap is dropped
  and count+time govern. Estimating bytes from vertex counts and presenting
  it as measured upload is forbidden. The implementation lane must confirm
  what the dispatcher/upload path actually exposes before this budget is
  claimed.
- Upload order = dispatch priority order. A finished far section never uploads
  ahead of a finished urgent section waiting in the same frame.
- Partial uploads are not a Stage 1 concept. A section upload is atomic;
  budgets choose *how many* sections, never split one.

### 3.3 Priority + ageing (no per-frame sort)

Pending sections live in **fixed priority buckets** (FIFO inside a bucket).
Dispatch pops from the highest non-empty bucket. Insert and pop are O(1);
there is no comparator, no heap churn, no allocation in steady state.

| Bucket | Who goes here | Max wait before ageing promotes |
|---|---|---|
| P0 Urgent | Section containing/adjacent to player; block break/place result the player is looking at; section that is currently a visible hole | dispatched next, debounce = 0 |
| P1 Near | Within ~2 chunks of player, or in frustum and near | ~100 ms |
| P2 Normal | In frustum, mid-distance; initial load inside render distance | ~500 ms |
| P3 Far | Out of frustum or far ring; speculative/background rebuilds | ~2 s, then promoted step by step |

Rules:

- **Ageing is mandatory.** Every bucket has a max wait; the amortised sweep
  promotes overdue entries one bucket up. P3 work under constant P0/P1 load
  still completes — slowly, but it completes. Starvation is a correctness bug
  (stale terrain), not a tuning choice.
- **Distance is computed at insert time** (chunk-ring distance from player),
  not re-evaluated per frame for every entry. A section's bucket is refreshed
  only on re-dirty or ageing promotion. Player movement does not trigger a
  registry-wide re-sort.
- **Frustum** input, if used, comes from vanilla's already-computed visible
  set — Stage 1 does not run its own frustum tests over all pending sections.
  If that set is not cheaply available at the hook, buckets are distance-only.
  Distance-only is acceptable for Stage 1; a wrong-but-cheap priority beats a
  precise-but-expensive one.
- **Re-dirty of a pending section** coalesces (one entry), keeps the *earliest*
  enqueue time (so ageing is honest), and may *raise* bucket (e.g. player
  walked toward it) but never lowers it.

### 3.4 Coalescing / debounce windows

| Case | Window | Why |
|---|---|---|
| P0 urgent | 0 ms — dispatch immediately | Block-break feedback must not lag. |
| P1 near | up to 1 frame | Collapse same-frame duplicate marks only. |
| P2 normal | up to 50 ms | Redstone/fluid/light updates re-dirty the same section repeatedly; one rebuild after the burst beats five during it. |
| P3 far | up to 100 ms | Nobody is watching; maximum coalescing. |
| Any bucket, hard cap | max wait in §3.3 | Debounce never overrides ageing. A section under continuous re-dirty (flowing water, active machine) must still rebuild at least at its max-wait cadence — debounce resets are capped, not infinite. |

Expected effect, to be measured not assumed: coalescing ratio
(`marksReceived / rebuildsDispatched`) is a headline Stage 1 metric. In
machine/redstone-heavy scenes it should be well above 1; in quiet terrain it
will be ≈1 and Stage 1 should be nearly invisible. Both outcomes are fine;
claiming a gain where the ratio is 1 is not.

### 3.5 Mode-dependent budgets

One budget set does not fit teleport and steady gameplay. Modes are detected
from observable state (loading screen, pending count, frame-time EMA), with
hysteresis so the mode cannot flap frame-to-frame.

| Mode | Trigger | Dispatch | Upload/frame | Notes |
|---|---|---|---|---|
| **Steady gameplay** | default | in-flight cap 1 (2-core) | 1.5 ms / 4 / 2 MiB | §3.1 values. |
| **Catch-up** (teleport, dimension change, respawn, render-distance increase) | pending > threshold (e.g. 256) or loading screen just ended | cap unchanged (still 1 — more builders on 2 cores steals from the server loading the chunks) | 3 ms / 8 / 4 MiB | Priority does the work here: near ring first, so the player sees solid ground fast while far rings fill in. Time-to-near-ring-complete is the metric, not time-to-everything. |
| **Loading screen / menu / pause** | no gameplay frame being presented | dispatch may continue for already-loaded sections; no new urgent work exists | budget relaxed (no frame to protect), still bounded per tick so the loading screen itself stays responsive | Never let upload block the "loading terrain" screen into looking hung. |
| **Emergency low-FPS** | frame p95 > 50 ms sustained ~2 s | P0/P1 only; P2/P3 dispatch paused (ageing still runs, max waits stretch ×4) | 1 ms / 2 / 1 MiB, I7 still applies | When the machine is drowning, Stage 1's job is to get out of the way, not to finish the far ring. Exit mode only after p95 recovers for ~2 s (hysteresis). |
| **Server-heavy** (integrated server MSPT > 40 ms sustained) | single-player tick pressure | non-urgent dispatch paused | unchanged | §2.2. The builder and the server are one resource on 2 cores. |

### 3.6 Adaptive controller (small, boring, bounded)

- One adaptive knob only: the upload byte/count budget scales within
  **[0.5×, 2×]** of the mode's base values.
- Signal: frame-time EMA vs target. Over target → shrink (multiplicative
  decrease); comfortably under → grow slowly (additive increase). AIMD, the
  standard shape, because it converges without oscillation.
- Adjust at most every 500 ms; ignore the first seconds after world load
  (everything is atypical then).
- The controller can never raise the in-flight cap, never disable ageing,
  and never break I7. If its inputs look insane (NaN, clock weirdness), it
  pins to base values and logs once.
- All other budgets are fixed constants from config. A scheduler with twelve
  self-tuning knobs is a scheduler nobody can debug from a user log.

---

## 4. Memory budgets (3.6 GiB total, `-Xmx1536m`)

Stage 1 must be nearly free in memory. It holds *references to pending work*,
not copies of the world. (Snapshots are Stage 2 and get their own budget.)

| Structure | Cap | Overflow behaviour |
|---|---|---|
| Dirty registry (pending sections) | ≤ 16,384 entries, and in practice ≤ loaded sections. Entry = primitive section key + bucket + enqueue time + reason byte, packed; target ≤ 64 B/entry → **≤ 1 MiB** at cap. | At cap: stop accepting into registry; new marks go straight to vanilla (I6) + counter. Never evict a pending entry silently (that would break I1). |
| Off-thread dirty ring | 1,024 slots, preallocated, no per-mark allocation | Full → caller bypasses to vanilla (§2.2). |
| Priority buckets | intrusive/FIFO over registry entries; no second copy of entries | — |
| Counters/diagnostics | fixed set of longs + small ring of recent fallback events (≤ 32) | ring overwrites oldest |
| **Stage 1 retained total** | **≤ 4 MiB** (inside the architecture-wide VEXOR retained ≤ 64 MiB / caches ≤ 48 MiB) | — |
| Per-frame allocation | **zero in steady state** on render thread (no boxed keys, no iterators over hash maps, no lambdas capturing per frame) | verified by allocation profiling in benchmark, not by hope |

Sizing sanity check: render distance 8 → 17×17 chunks × 24 sections ≈ 6,900
sections; RD 12 → ≈ 15,000. The 16,384 registry cap therefore covers "every
loaded section dirty at once" at sane low-end render distances, and the
overflow path (straight to vanilla) covers the rest honestly instead of
pretending a bigger registry is free. On this machine RD 12 in a large pack
is already a memory problem vanilla-side; Stage 1 must not add to it.

Implementation note: prefer primitive-key structures (own open-addressing map
or arrays) over `HashMap<Long, …>` boxing. If a boxed map is used in a first
cut, its real retained size must be measured and charged against the 4 MiB;
"probably small" is not a budget.

Heap context: with `-Xmx1536m` on 3.6 GiB usable, the JVM heap, integrated-GPU
shared memory, OS, and Minecraft native/driver memory all compete, and the
machine already swaps under load. Stage 1's 4 MiB is deliberately trivial;
its real memory contribution is *indirect* — fewer redundant rebuilds means
fewer transient mesh buffers alive at once. That effect is measured via
allocation/GC metrics in the benchmark, not claimed here.

---

## 5. Vanilla fallback

Fallback exists at three scopes. All three are normal operation, not errors.

### 5.1 Per-section fallback (routine)

A single section bypasses Stage 1 scheduling and is handed to vanilla
immediately when:

- dirty reason is unknown/unrecognised;
- the section involves content Stage 1 does not understand (unknown modded
  block entity / model path flagged by compat layer);
- registry or ring is full (§4);
- the mark arrives during fallback/drain (§5.3);
- config or preset says so for that category.

Per-section fallback is counted by reason code. A rising unknown-reason rate
is a compat signal, surfaced in diagnostics — not silently absorbed.

### 5.2 Subsystem fallback (Stage 1 off, vanilla scheduling)

The whole scheduler steps aside. Triggers in §6. Behaviour:

1. Set pass-through flag. From this instant, every new dirty mark goes
   directly to vanilla exactly as if VEXOR were absent.
2. **Drain:** every pending registry entry is handed to vanilla dirty-marking
   exactly once (vanilla dirty-marking is idempotent, so a section vanilla
   already knows about is harmless; a section only we knew about is the one
   I1/I2 exist to protect).
3. In-flight vanilla compiles are **not cancelled**. They finish and upload
   through the vanilla path. Cancelling mid-compile/mid-upload to "clean up"
   risks exactly the holes fallback exists to prevent.
4. Generation counter increments; any stale Stage 1 callback/observation from
   before the fallback is ignored by generation check.
5. Registry and ring are cleared and their memory released (not kept warm
   "just in case" — on 3.6 GiB, dead retained memory is a bug).
6. Settings/overlay shows Stage 1 as **disabled with reason** in plain words.
   Silent fallback that looks like "VEXOR does nothing" destroys trust and
   makes bug reports useless.

### 5.3 Fallback is not re-entered mid-session

Once subsystem fallback triggers, Stage 1 stays off for the rest of the
session. No auto-retry, no flapping between schedulers. Re-enable happens on
next launch (if config still enables it and §6.3 crash-loop guard allows), or
by explicit user toggle in settings, which runs the same drain in reverse
(start with empty registry; vanilla's existing pending work is left alone —
Stage 1 only schedules marks it receives from that point on).

### 5.4 Kill switches (user/compat control, in precedence order)

1. `early.properties`: `renderer.stage1=false` — read before mixins apply;
   Stage 1 hooks are not installed at all. This is the "get me back to
   vanilla no matter what" switch and must work even if TOML config is broken.
2. NeoForge TOML config / preset: normal enable/disable, budget overrides
   within clamped ranges (bad value → safe default + log, never crash).
3. Compat layer: known-incompatible mod present (e.g. another renderer
   replacement) → Stage 1 does not activate; reason recorded and shown.
   Stage 1 never fights another renderer for the same hooks.
4. Runtime fallback (§5.2): automatic, reason recorded.

Dedicated server: Stage 1 is client-only. No Stage 1 class is loaded on a
dedicated server; the integrated server in single-player is unaffected except
for the dispatch-pausing courtesy in §3.5.

---

## 6. Failure recovery

### 6.1 Failure classes and responses

| Failure | Detection | Response |
|---|---|---|
| Exception in VEXOR scheduling/intake/ageing code | catch at Stage 1 entry points (never let it propagate into vanilla's frame loop) | Section → vanilla; counter++. **3 exceptions in 60 s, or any exception during drain → subsystem fallback (§5.2).** |
| Invariant violation (I1 audit imbalance, negative pending, bucket corruption) | cheap audit counters checked per frame; full audit on fallback/shutdown | Immediate subsystem fallback. Invariants are not "mostly true"; one violation means our model of the state is wrong and vanilla must take over. |
| Queue/registry overflow | cap checks (§4) | Per-section bypass; sustained overflow (>10% of marks bypassing over 60 s) → subsystem fallback with reason "overloaded", because a scheduler bypassing everything is just overhead. |
| Upload-path error / GL error attributable to our ordering | error surfaced from vanilla upload call | Subsystem fallback. We do not retry GL work. |
| Watchdog: Stage 1 render-thread slice overruns its budget repeatedly | slice timing (§3.1); e.g. >2 ms in 5 frames within 10 s | First: shrink budgets (emergency mode). If it persists: subsystem fallback. The scheduler must never become the stutter. |
| Compile starvation: pending P0 older than ~1 s | ageing audit | Force-dispatch P0 (break in-flight cap for P0 only, once), log. Repeated starvation → fallback; something upstream is wedged. |
| OutOfMemoryError anywhere near Stage 1 | catch only to release registry/ring, then rethrow/fallback — **never swallow OOM and continue as if healthy** | Release Stage 1 memory, subsystem fallback, plain-language log suggesting lower render distance. OOM recovery beyond freeing our 4 MiB is not ours to promise. |
| Mixin apply failure at load | loader/mixin framework | **Fail loud at startup** (per architecture: render mixins fail loud), with a message naming the kill switch. A half-applied renderer hook that fails soft into undefined behaviour is worse than a clear startup failure the user can act on. This is the one Stage 1 failure that is *not* fail-open, because at load time there is no safe partial state to open to. |
| Dimension change / disconnect / resource reload | lifecycle events | Drain pending to vanilla (or discard only if vanilla is discarding the whole level renderer anyway — and only then), clear registry, reset counters' session scope, keep mode/controller state reset to base. No state leaks across worlds. |

### 6.2 Circuit breaker shape

```text
HEALTHY ──(isolated fault)──> HEALTHY        (per-section fallback, counted)
HEALTHY ──(repeated / invariant / watchdog)──> FALLBACK_VANILLA (latched, §5.3)
FALLBACK_VANILLA ──(next launch or explicit user toggle)──> HEALTHY
```

There is no half-open probing state. Probing a renderer scheduler with live
terrain to see if it crashes again is how you get invisible chunks in a bug
report with no repro.

### 6.3 Crash-loop guard

- On clean shutdown / clean world exit, clear a small "renderer session"
  marker. If the marker survives (crash/kill) **twice in a row** with Stage 1
  enabled, next launch starts with Stage 1 disabled and a plain message:
  "Renderer scheduling was turned off because the game closed unexpectedly
  twice. You can turn it back on in settings." User re-enable clears the count.
- The guard blames Stage 1 conservatively (the crash may not be ours) because
  the cost of a false disable is "vanilla scheduling" and the cost of a false
  enable is a crash loop on a machine with no headroom. Asymmetric costs,
  asymmetric policy.
- Marker handling itself must be failure-proof: unreadable/corrupt marker →
  treat as no marker, log, continue. The safety mechanism must never be the
  thing that breaks startup.

### 6.4 Logging / diagnostics on failure

Every fallback (per-section reason aggregates, subsystem always) records:
reason code, mode, pending count at the time, in-flight count, coalescing
ratio so far, frame p95, and mod/compat context if relevant. One clear log
line at subsystem fallback; per-section events are counters, not log spam
(a log file written per dirty section is its own performance bug on a slow disk).
FPS Box / settings shows current state: `Renderer scheduling: On / Off (reason)`.

---

## 7. Config surface (Stage 1 only)

Kept deliberately small. Presets set these; Expert page may expose them;
defaults are the §3 values.

| Key | Default | Range/clamp | Restart? |
|---|---|---|---|
| `renderer.stage1.enabled` | true (unless compat/kill switch) | bool | no (toggle drains, §5.3) |
| `renderer.stage1.maxInFlight` | auto (§2.2) | 1–4 | no |
| `renderer.stage1.uploadBudgetMs` | 1.5 | 0.5–4.0 | no |
| `renderer.stage1.uploadMaxSections` | 4 | 1–16 | no |
| `renderer.stage1.debounceFarMs` | 100 | 0–250 | no |
| `early.properties: renderer.stage1` | true | bool | yes (pre-mixin) |

No config key may disable ageing, the progress guarantee, the invariant
audit, or fallback. Those are not preferences.

---

## 8. Acceptance criteria (gate M5a, measurable)

Stage 1 passes only if **all** hold, measured per benchmark rules
(5 reps, correctness gate before any perf claim, median reported):

1. **Correctness:** zero invisible/missing sections in golden scenes and
   ATM10 Lite; fluids, glass, leaves, Create contraptions correct; screenshot
   diff vs vanilla clean. Any hole = fail, regardless of FPS.
2. **No regression:** p95/p99 frame time not regressed vs vanilla in steady
   scenes; empty/sparse scene regression ≤2%.
3. **Teleport/catch-up:** time-to-near-ring-complete no worse than vanilla;
   ideally better (priority doing its job) — claim only if measured.
4. **Coalescing:** ratio reported per scene; gain claims only where ratio
   and frame times actually move.
5. **Budgets held:** Stage 1 render-thread slice ≤0.25 ms p95; upload caps
   respected (I7 exceptions counted); registry/ring caps never exceeded;
   zero steady-state allocation on render thread (profiled).
6. **Memory:** Stage 1 retained ≤4 MiB; no swap growth attributable in soak;
   leak check: join/leave world ×10 returns to baseline.
7. **Fallback drills (fault injection, must all pass):**
   - kill switch on → hooks absent, vanilla behaviour;
   - forced exception ×3 → subsystem fallback, no lost sections (I1 audit
     balances), world visually complete;
   - registry overflow forced → bypass + counter, no hole;
   - user toggle off/on mid-session → drain correct both ways;
   - crash-loop guard: two unclean exits → Stage 1 off next launch with message;
   - dimension change with large pending queue → no stale sections, no leak.
8. **Low-end soak:** 30 min on reference-class settings (RD 8, `-Xmx1536m`),
   no fallback triggered in normal play, no watchdog trips. A Stage 1 that
   falls back during ordinary play on the target machine has failed even if
   it is fast on a desktop.

---

## 9. Open questions for implementation lane

1. Exact 1.21.1 (Mojang-mapped) hook points for: dirty marking, dispatch,
   upload — and which of them expose upload size (§3.2/I8). Verify against
   the actual mappings for the pinned NeoForge version; do not code from
   memory of older versions.
2. Does vanilla's dispatcher expose in-flight/completion state cleanly enough
   to gate dispatch with permits, or is a wrapper around the dispatch call
   needed? Prefer the smallest hook that achieves the cap.
3. Is vanilla's visible-section set cheaply readable for bucket assignment,
   or distance-only buckets (§3.3)?
4. Interaction order with other VEXOR lanes that also want the single
   background slot on 2 cores (recipe cache etc.) — global worker-budget
   arbitration lives in core; Stage 1 registers its claim, core decides.
5. ATM10 Lite shipped NeoForge version pin (already open in
   IMPLEMENTATION-STATUS) — hook verification depends on it.

---

## 10. One-paragraph summary

Stage 1 makes vanilla's renderer do the same work in a better order with
bounded bursts: coalesce duplicate dirty marks, rebuild near/urgent sections
first with ageing so nothing starves, cap in-flight compiles at 1 on the
2-core reference machine, cap upload by time/count/bytes per frame, spend
≤0.25 ms/frame and ≤4 MiB doing it, and — the moment anything looks wrong —
hand every pending section back to vanilla exactly once and get out of the
way for the rest of the session. On a 3.6 GiB machine that already swaps,
the win is not more threads; it is fewer, better-spaced rebuilds and a
scheduler that can always prove it lost nothing.
