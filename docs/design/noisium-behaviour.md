# Part 2 — Worldgen noise optimisation: behaviour spec + design

Date: 2026-12-26. Spec source: parent task behaviour description only.
No upstream (Noisium/Majium) code, names, constants, config keys, or mixin
targets were read. Perlin/gradient noise, octaves, permutation tables are
standard textbook terms (Perlin 1985/2002; improved Perlin fade curve).

## Package placement decision

`com.arzh.vexor.world`, NOT `com.arzh.vexor.client.render.world`.
Worldgen runs on server/common threads; common code must never touch client
classes, and a `client.render` package would invite exactly that coupling
(and class-loading hazards on a dedicated server). The renderer tree stays
client-only; this module is common, pure Java, zero Minecraft imports.
Wiring into Minecraft's worldgen (adapter/mixins) is a later platform part.

## Behaviour to preserve

Inputs: a seed, sample coordinates (x, y, z doubles), octave parameters.
Outputs: a deterministic noise value per coordinate.

Hard requirements:
- **Gameplay-identical output.** Same seed + same coordinates + same
  parameters = bit-identical value, across instances, across cache hit/miss,
  across batch/single calls, across gate on/off. Caching must never change
  a value, only avoid recomputing it.
- **Fail-open.** Any error in the optimised path falls back to direct
  uncached evaluation and returns that value. The optimisation layer must
  never throw into worldgen and never return a placeholder.
- **Gate + diagnostics.** One switch disables the whole optimisation layer
  (direct evaluation); counters expose queries/hits/misses/failures so the
  benefit (or lack of it) is measurable, not claimed.
- **Bounded memory.** Memoisation is capped; a long generation session
  cannot grow it without limit.

Optimisation behaviours implemented (from first principles):
1. Sampler reuse: permutation/gradient setup paid once per seed, not per query.
2. Memoisation of identical coordinate queries within a generation pass
   (worldgen commonly re-asks the same lattice points for neighbouring
   columns/features).
3. Batch sampling into caller-owned arrays: no per-sample allocation.
4. Allocation-free inner loop: primitive math only, no boxing, no streams.

Edge cases:
- Octave count 0 or negative: rejected at construction (a zero-octave field
  is a constant, which is a caller bug, not a noise field).
- Very large coordinates (world border ~3e7 blocks, scaled frequencies):
  lattice cell taken via floor, fractional part in [0,1); permutation index
  masked to 8 bits, so no overflow path.
- NaN coordinates: propagated as NaN value, never cached (NaN != NaN would
  poison key equality); counted as a query, returned as-is.
- Cache collisions: a different coordinate mapping to an occupied slot
  replaces it (counted); correctness unaffected because keys are compared
  exactly (raw double bits) before a hit is served.
- Concurrent use: memo slots are volatile-published immutable entries;
  races can cause a duplicate computation or a lost cache entry, never a
  wrong value. Counters are atomic.

What must stay identical vs direct evaluation: every returned double,
bit for bit. What may differ: timing, memory use, counter values.

## Design (own architecture)

Types (all invented here, checked against docs/OLD-NAME-LIST.txt — zero
collisions): `SampleSource`, `GradientField`, `OctaveStack`, `NoiseMemo`,
`BatchSampler`, `FieldGate`, `FieldCounters`, `GuardedField`.

- `GradientField`: one octave of 3D gradient noise. Permutation built by
  Fisher–Yates shuffle driven by a xorshift64 generator seeded through a
  SplitMix64-style integer finaliser (standard published mixing constants,
  credited in code). 12 edge gradients of a cube (textbook set), quintic
  fade. Output scaled to roughly [-1, 1] by the theoretical gradient-dot
  bound, documented in code.
- `OctaveStack`: N `GradientField`s, seeds decorrelated per octave by
  golden-ratio stride through the same finaliser; frequency ×lacunarity,
  amplitude ×persistence per octave; result divided by amplitude sum so
  range is octave-count independent.
- `NoiseMemo`: direct-mapped, power-of-two slot table, exact key compare
  on raw double bits, replace-on-collision. Chosen over LRU: O(1), no
  linked-list churn, no allocation after construction, and worldgen reuse
  is short-lived/local so recency tracking buys little. Default 8192 slots
  (derived in code: a chunk column pass re-asks on the order of thousands
  of points; ~40 bytes/slot ≈ 320 KB worst case).
- `BatchSampler`: grid and point-list sampling into caller arrays.
- `GuardedField`: composition root — gate check, memo path, catch-all
  fallback to direct evaluation, failure trips the gate off (configurable)
  so a broken optimised path costs one failure, not one per query.

Why this differs from an upstream-style design: no mixins, no patched
Minecraft noise classes, no config keys, no replacement of vanilla sampler
internals. It is a standalone value-identical field + memo layer that a
future adapter can call; if the adapter never lands, nothing in worldgen
changes. Constants (8192 slots, 16-octave cap, golden stride) are derived
in code comments, not copied.

## Known gaps

- No Minecraft adapter: nothing calls this from worldgen yet (platform part).
- Identical-output guarantee is vs this module's own direct evaluation.
  Matching vanilla Minecraft's exact noise values would require implementing
  vanilla's algorithm/seed handling — explicitly out of scope and would be
  a different provenance question; logged in GAPS.md.
- Runtime in Minecraft: NOT_RUN. No FPS/worldgen-speed claim made.
