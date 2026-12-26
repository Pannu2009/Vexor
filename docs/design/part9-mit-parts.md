# Part 9 — MIT parts: decision + replacements (2026-12-26)

Spec source: Part 9 assignment (behaviour descriptions only). No upstream
code, names, constants, config keys, mixin targets, or assets consulted.
Old-tree artefact used: `docs/OLD-NAME-LIST.txt` identifiers, collision
check only. No part of this tree contains upstream code, so no MIT notice
is required *for this tree*; MIT notices in the Majium tree stay untouched
until each replacement is shipped there and verified (LICENCE-LOG.md).

Decision for all five: **replace with own code** — each behaviour is small
enough that keeping upstream code (and its notice/maintenance surface) is
not justified. All are pure-Java cores with gate + counters, fail-open,
no Minecraft types; adapters/wiring are gaps, not stubs.

## 1. Blockstate/memory dedup (FerriteCore behaviour) → `com.arzh.vexor.memory`
Behaviour: many equal immutable state objects should share one instance;
property sets encode to a compact key for table lookup.
Own design: `StateKeyPacker` packs small-domain property values into a long
(field widths derived from domain sizes, overflow rejected, never silently
truncated). `InternPool` canonicalises values by key with a hard capacity;
at capacity it stops interning new keys (fail-open: caller keeps its own
instance, correctness unchanged) instead of evicting live canonical
instances, which would break identity guarantees. Counters: hits, misses,
refusals. Gate off = pass-through.
Differs from upstream-style: no bytecode/mixin trickery, no weak-ref
machinery; explicit pool the caller owns, identity guarantee scoped to
pool lifetime, documented.

## 2. XP orb merging (Clumps behaviour) → `com.arzh.vexor.logic`
Behaviour: nearby experience orbs combine into fewer, larger orbs; total
experience value is preserved exactly.
Own design: `OrbMerger` takes orb snapshots (position, value, age),
greedily clusters within a merge radius using a spatial hash grid (cell =
radius, derived so only 27 neighbouring cells need checking), caps merged
value per orb (overflow stays as a separate orb, never destroyed), and
respects a minimum age so freshly spawned orbs are not instantly merged.
Value conservation is an invariant, tested. Gate off = input unchanged.
Constants: radius/cap/age are constructor parameters with derived defaults
documented in code (radius tied to typical pickup range scale, cap tied to
avoiding one orb holding unbounded value).

## 3. Recipe lookup caching (FastSuite behaviour) → `com.arzh.vexor.logic`
Behaviour: repeated recipe lookups for the same inputs are served from a
cache; a datapack/reload invalidates everything.
Own design: `RecipeSignature` is an order-sensitive fingerprint of input
item ids + counts bucketed by "enough" thresholds the caller supplies;
`RecipeIndex` is a bounded cache keyed by signature with a generation
counter — `invalidateAll()` bumps the generation, stale entries are
ignored lazily (no map clear storm). Negative results cached too (misses
are the expensive case). Counters: hits, negative hits, misses, evictions.
Fail-open: cache error/gate off = direct lookup via caller function.

## 4. AI task throttling (AI Improvements behaviour) → `com.arzh.vexor.logic`
Behaviour: expensive AI goal/task evaluations are spread across ticks
instead of all running every tick. **Opt-in, default OFF** (gameplay-
affecting), never in presets.
Own design: `TaskThrottle` is a round-robin scheduler: each registered
task gets a period (ticks) and phase offset derived from its id hash so
tasks do not synchronise; a per-tick budget caps evaluations, overflow
defers to next tick (never drops). Exempt tasks always run. When disabled
(the default), every task runs every tick — vanilla-identical scheduling.
Counters: evaluations, deferrals, exempt runs.

## 5. Leak diagnostics (AllTheLeaks behaviour) → `com.arzh.vexor.diag`
Behaviour: detect objects/registrations that grow without bound or outlive
their owner; diagnostics only, never changes gameplay.
Own design: `LeakWatch` tracks named counters/gauges sampled over time and
weakly-held watched objects; `GrowthTracker` fits a simple slope over a
ring of samples and flags sustained growth past a derived threshold;
`WatchReport` renders a plain-text summary. Watching uses weak references
so the diagnostic itself cannot leak what it watches. Gate off = no
sampling, zero overhead path.

## Gaps (honest)
No Minecraft adapters for any of the five; nothing calls these yet.
Behaviour preserved is the pure logic layer, tested standalone.
Runtime NOT_RUN. No FPS/parity/licence-clear claims.
