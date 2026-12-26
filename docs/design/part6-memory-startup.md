# Part 6 — memory + startup behaviours (design, written before code)

Spec source: Part 6 assignment (behaviour list only). No upstream code,
names, constants, config structure, or mixin targets consulted. Four small
behaviours, each separate; no single giant structure. Common code
(`com.arzh.vexor.memory`, `com.arzh.vexor.startup`), no client classes.
Every behaviour: gate, fail-open, diagnostics counters. Gameplay output
must be identical; these are allocation/scheduling optimisations only.

## (a) Duplicate-resource / model deduplication
Behaviour: identical immutable payloads (byte arrays / model-like records)
requested many times should share one canonical instance, so memory holds
one copy. Input: key + payload supplier. Output: canonical instance;
equal payloads return the identical object. Edge cases: supplier throws
(fail-open: propagate? No — return supplier result uncached on cache-layer
failure, never swallow supplier's own exception silently: count it and
rethrow only if caller asked strict; default fail-open returns fresh),
null payload rejected, unbounded growth prevented by entry cap with
eldest eviction (evicted canonical may be re-created; identity guarantee
holds only while resident — documented).
Design: `CanonicalPool` — access-ordered LinkedHashMap keyed by
caller-supplied key, value = canonical instance; content equality is the
caller's key responsibility (documented), avoiding hashing large payloads
on every lookup. Counters: hits, misses, evictions, failures.

## (b) Lazy / deferred initialisation queue
Behaviour: non-critical init work deferred until first use or an idle
slice; dependencies run before dependents; each task runs at most once.
Edge cases: dependency cycle (detected at registration/planning, reported,
tasks in cycle never run — fail-open: caller proceeds without them),
task throws (counted, marked failed, dependents still run? No: dependents
of a failed task are skipped and counted, because their precondition is
unmet; unrelated tasks unaffected), duplicate registration rejected.
Design: `DeferredInit` — registry + Kahn topological drain with a
caller-supplied nanosecond budget per drain call; state machine
PENDING/RUNNING/DONE/FAILED/SKIPPED.

## (c) Memory accounting + bounded caches
Behaviour: caches bounded by entries and estimated bytes; eviction keeps
totals within bounds; accounting is exact for tracked entries.
Design: `BoundedStore` — access-ordered map, per-entry byte weight from
caller-supplied weigher, evict eldest until within both bounds; an entry
heavier than the whole byte bound is not stored (fail-open: caller keeps
its own reference). `HeapAccountant` — atomic counters (entries, bytes,
evictions, oversize rejections) fed only by real store events; snapshot
record. Constants: defaults derived in code comments (entry/byte caps are
constructor parameters; defaults sized from a stated fraction of a
2 GiB heap assumption, documented as tunable, not copied).

## (d) Startup task ordering / budget
Behaviour: startup tasks have declared cost estimates and priorities;
planner orders them so high-priority work fits a time budget first,
deferring the rest. Edge cases: estimate <=0 treated as 1 unit; task
costlier than whole budget still scheduled first if highest priority
(progress guarantee); deterministic tie-breaking by registration order.
Design: `StartupPlanner` — stable sort by (priority desc, cost asc,
registration seq), greedy fill, remainder deferred list. Pure function,
no threads. `StartupBudget` value type validates budget > 0.

## Differences from upstream-style design
Small independent types with explicit gates/counters instead of one
monolithic patch set; no mixins, no config keys, no reflection; identity
and eviction semantics documented as contracts with tests. Minecraft
adapters (resource reload hooks, model loading hooks, lifecycle events)
are NOT in this part — logged in GAPS.md.
