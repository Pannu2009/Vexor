# ChronicBrain Behavior Table (Phase 5)

`BehaviorPolicy` (`common/src/main/java/com/arzh/vexor/chronicbrain/BehaviorPolicy.java`)
is the behavior table as a **pure decision policy**: inputs in, one
`Decision` out. It applies nothing, does no I/O, reads no clock, and
never mutates gameplay state — no entities, blocks, player state, world
data, or saved player settings are ever touched by a decision. The only
lanes it can tighten are optional/background work, derived caches,
optional extra rendering, and the order of queued chunk work; every one
of those is reversible and lossless (deferred work still runs, trimmed
caches regrow, queue order is not queue contents).

## Observe-safe defaults

- `BrainConfig.defaults()` is observe-only, and `Inputs.defaults()` /
  `decide(null)` are observe-only with all signals unknown.
- Every `Decision` echoes `observeOnly`; while it is set, no consumer
  may act on the decision. `ChronicSuiteInit` opts the live brain in
  (`withObserveOnly(false)`), so in game the decision is applied every
  tick by `ActionLadder`: RAM cache trim via the `CacheRegistry`,
  CPU background defer via loader/stream pump budgets, chunk-queue
  order and extra-render budget via host gates registered through
  `ChronicSuiteInit.registerMeshingGate/registerDistanceCap`,
  idle maintenance slices, and stepwise RECOVERY restore (budgets
  tighten immediately, loosen by at most 25% per dwell interval).
  Cross-thread lanes are volatile hand-offs applied by the owning
  thread — no `System.gc`, no chunk unload, no Minecraft state
  mutation off-thread.
- Unknown signals (negative / NaN) never trigger a lane on their own.
  The pressure state alone still selects the base row.

## Base row by pressure state

Budgets are fractions of the lane's normal budget (1.00 = untouched).
Cache-keep fractions match `ActionLadder` exactly, so policy and ladder
never disagree.

| State     | Background budget | Defer background | Cache keep | Clear soft caches | Extra-render budget | Chunk order   | Priority radius |
|-----------|-------------------|------------------|------------|-------------------|---------------------|---------------|-----------------|
| NORMAL    | 1.00              | no               | 1.00       | no                | 1.00                | FIFO          | —               |
| WATCH     | 0.75              | no               | 0.75       | no                | 0.75                | FIFO          | —               |
| PRESSURE  | 0.25              | yes              | 0.50       | no                | 0.50                | NEAREST_FIRST | 8 chunks        |
| CRITICAL  | 0.00              | yes              | 0.40       | no                | 0.25                | NEAREST_ONLY  | 4 chunks        |
| EMERGENCY | 0.00              | yes              | 0.00       | yes               | 0.00                | NEAREST_ONLY  | 2 chunks        |

"Extra rendering" means optional work only (extra passes, optional
effects, refreshes). It is a budget for Vexor's own optional rendering,
never a rewrite of the player's graphics settings.
`avoidExtraRendering` is true whenever the extra-render budget is < 1.

## Signal overrides (lane-local, tighten only)

A hot signal tightens only its own lane, earlier than the global state
would. Overrides take the minimum budget; they never loosen a lane.
Queue (50–500) and frame (33–100 ms) thresholds mirror the
`PressureScore` ramps so the table and the score agree on "busy".

| Situation | Signal | Decision |
|-----------|--------|----------|
| CPU pressure | cpu ≥ 0.85 | defer background work, background budget ≤ 0.25 |
| CPU severe | cpu ≥ 0.95 | background budget 0.00 |
| RAM pressure | ram ≥ 0.85 | trim caches to keep ≤ 0.50 |
| RAM severe | ram ≥ 0.95 | trim caches to keep ≤ 0.40 (soft-cache clear stays EMERGENCY-only) |
| GPU pressure | gpu ≥ 0.85 | avoid extra rendering, extra-render budget ≤ 0.25 |
| GPU severe | gpu ≥ 0.95 | extra-render budget 0.00 |
| Frame pressure (only when GPU unknown) | frame p95 ≥ 50 ms | avoid extra rendering, budget ≤ 0.50 |
| Frame severe (only when GPU unknown) | frame p95 ≥ 100 ms | extra-render budget ≤ 0.25 |
| Chunk queue building | queue ≥ 50 | NEAREST_FIRST (nearby chunks prioritized) |
| Chunk queue backlog | queue ≥ 200 | NEAREST_FIRST inside 8 chunks, far chunks deferred |
| Chunk queue flooded | queue ≥ 500 | NEAREST_ONLY inside 4 chunks, far chunks deferred |

Frame p95 is a milder rendering proxy than a real GPU signal because
slow frames can also be CPU-bound; it is ignored when a GPU ratio is
known. From a `MetricsSnapshot`, RAM is the worse of heap and old-gen
occupancy, and CPU/GPU/idle stay unknown until a host supplies them
(`Inputs.withCpuRatio` / `withGpuRatio` / `withIdleMs`).

Far chunks are **deferred, never dropped**: they run when the queue
drains or the state steps down. `deferFarChunks` is true for
NEAREST_ONLY, and for NEAREST_FIRST once a radius applies.

## Idle maintenance

Maintenance (cache compaction, index cleanup, and similar derived-data
housekeeping) is allowed only when **all** of these hold:

- idle ≥ 30 s,
- state is NORMAL,
- not recovering,
- no lane is hot (no CPU/RAM/GPU/frame/queue override fired).

The slice is bounded and must be interruptible: ≤ 4 ms, or ≤ 16 ms
after ≥ 5 min idle. Any pressure ends it on the next decision.

## Recovering: restore budgets gradually

When the state has just stepped down (`previousState` more severe than
`state`), the decision is `recovering` and budgets restore one step at
a time instead of snapping back to full:

- `restoreBudgetFraction` is the new state's ceiling: NORMAL 1.00,
  WATCH 0.75, PRESSURE 0.50, CRITICAL 0.25, EMERGENCY 0.00.
- `maxRestoreStepFraction` is 0.25 per decision. On the final step into
  NORMAL, background, extra-render, and cache-keep ceilings are 0.75
  for that decision; the next decision may lift them to 1.00.
- The state machine's dwell (default 5 s) already spaces the steps, so
  a borderline machine cannot thrash its lanes up and down.
- Maintenance stays off while recovering; restoring normal budgets
  takes precedence over housekeeping.

In `ChronicBrain`, `previousState` is the state at the previous tick,
so `recovering` is true for exactly the first tick after a step down.

## Primary mode label

`Decision.mode` is a log label only; the lane flags carry the full
detail when several situations hold at once. Priority:
RAM_PRESSURE (RAM override, CRITICAL, or EMERGENCY) > CPU_PRESSURE >
GPU_PRESSURE > CHUNK_BACKLOG > RECOVERING > IDLE > base state
(NORMAL, or CPU_PRESSURE for WATCH/PRESSURE with no hot signal).
`Decision.reasons` records every trigger that fired
(`STATE`, `CPU`, `RAM`, `GPU`, `FRAME`, `CHUNK_QUEUE`, `IDLE`,
`RECOVERING`), and `describe()` renders one log line, e.g.
`behavior=RAM_PRESSURE observe bg=25% defer-bg cacheKeep=50% extraRender=50% avoid-extra-render chunks=NEAREST_FIRST@8 defer-far reasons=[STATE, RAM]`.
