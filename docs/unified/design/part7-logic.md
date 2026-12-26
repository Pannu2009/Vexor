# Part 7 — game-logic behaviours (design note, written before code)

Spec source: Part 7 behaviour assignment only. No upstream code, names,
constants, config keys, or mixin targets consulted. Module
`com.arzh.vexor.logic` is common code: no client classes, no Minecraft
types at all in this part (adapters are a later wiring part).

Rule for the whole part: gameplay-identical output, or opt-in default-off
where behaviour would change. Every feature has a gate and counters;
fail-open means a failure returns the unoptimised answer, never a wrong one.

## (a) Spatial entity index — `EntityGrid`
Behaviour: insert/move/remove entities by id at (x,y,z); query all ids in an
axis-aligned box or within a radius. Identical-output argument: the grid is
only an acceleration structure — query results are defined as exactly the
set a brute-force scan over all entities would return, and the tests prove
set equality on random sets including moves/removals and negative coords.
Design: uniform grid, cell edge 16 blocks (one chunk section — chosen so a
section's entities share a cell and neighbour queries touch few cells; a
standard Minecraft dimension, not an upstream constant). Cells in a hash
map keyed by packed cell coords (21 bits/axis biased, covers ±16M blocks of
cells, beyond the ±30M-block world border at cell granularity... cell coord
range is border/16 ≈ 1.875M, well inside 2^20). Entities also in an id map
for O(1) move/remove. Query scans overlapped cells then filters exactly —
filtering is what makes output identical regardless of cell size.

## (b) AI goal/task scheduler — `GoalScheduler`
Behaviour: many recurring tasks (goals), each run costs work units; a tick
has a budget; scheduler decides which tasks run. Identical-output argument:
this one is *not* output-identical by nature — deferring a goal changes
timing. Therefore: default budget is effectively unbounded unless a caller
opts into a finite budget (documented), and within a finite budget the
policy is deficit round-robin so no task starves: every task's long-run
share is proportional to its weight, proven by fairness test. Tasks that
must run every tick are marked urgent and bypass budget (counted).
Design differs from a priority-queue design: DRR with per-task deficit
counters, O(1) amortised per run, no heap, no allocation after registration.

## (c) Physics collision broadphase — `CollisionBroadphase`
Behaviour: given AABBs, return candidate overlapping pairs for narrowphase.
Identical-output argument: candidate set must be a superset of true
overlaps and — stronger, and tested — exactly the brute-force overlap set
for closed AABBs, so narrowphase sees identical input. Design:
sweep-and-prune on the x axis (textbook method): sort by minX, active list
pruned when maxX < current minX, exact y/z overlap test for survivors.
Endpoint touching counts as overlap (closed intervals), matching brute
force in tests including degenerate zero-size boxes.

## (d) Allocation-light collections — `RingQueue`, `ObjectPool`
Behaviour: bounded FIFO ring with overwrite-oldest or reject policy chosen
by caller; object pool with factory + reset hook. Identical-output: pure
data structures, semantics defined here and tested (order, wraparound,
reuse identity, reset called exactly once per release, double-release
rejected). Power-of-two capacity for mask indexing; growth is caller's
choice via new instance, never silent (bounded memory is the point).

## (e) Block-entity tick distance gate — `TickDistanceGate`
Behaviour-changing (skipping ticks changes gameplay), therefore **opt-in,
default off**: constructed disabled; disabled gate answers "tick" for
everything, which is exactly vanilla behaviour. When a user enables it,
entities beyond a caller-supplied squared distance may skip, with a
minimum tick interval guarantee (every entity ticks at least once per N
ticks, N caller-supplied) so nothing freezes forever. Counters record
allowed/skipped. Never enabled by presets (enforced at config layer,
noted in GAPS).

## Gate + counters — `LogicGate`, `LogicCounters`
One gate per feature instance; counters are plain longs with snapshot.
Fail-open: gate off or error → unoptimised path.

## Known gaps
No Minecraft adapter (nothing calls this yet); scheduler budget policy is
opt-in and unmeasured in game; grid is single-threaded (server thread
assumption documented); runtime NOT_RUN.
