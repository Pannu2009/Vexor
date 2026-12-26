# vault — section storage design note (2026-12-26)

Spec source: behaviour spec item 2 in the rebuild request + ARCHITECTURE.md
(4×4×4 buckets, ledger from actual bytes). No Sodium/Majium code, names,
constants, or layout consulted. Only `docs/OLD-NAME-LIST.txt` was checked for
type-name collisions: `SectionVault`, `VaultBucket`, `SlotHandle`,
`MemoryLedger`, `MeshPayload` — none present, no renames needed.

## Behaviour

Store one baked mesh payload per chunk section, keyed by
`core.SectionAddress`. Render thread reads payloads to draw; bake workers
write finished payloads and invalidate neighbours. Storage must be bounded:
when held bytes exceed a configured budget, old data is evicted and those
sections simply re-bake later (fail-open, never an error).

## Data structures (own choices)

- **Buckets of 4×4×4 = 64 slots** (per ARCHITECTURE.md). Bucket coordinates
  are section coordinates arithmetic-shifted right by 2, which is floor
  division by 4 and therefore correct for negative coordinates. Slot index
  packs the low 2 bits of each axis: `x | y<<2 | z<<4`.
- **Bucket key packed into one `long`**: 21 bits per axis. Justification from
  Minecraft limits: world border is just under 30,000,000 blocks, i.e. under
  1,875,000 sections per axis, which fits in 21 signed bits (±1,048,576 is
  NOT enough for section coords, but bucket coords are section/4, under
  468,750, comfortably inside). Packing is validated and throws on
  out-of-range input rather than silently aliasing.
- **`MeshPayload`** is an immutable holder of the actual byte arrays
  (packed vertices, indices) plus quad count. It defensively copies on
  construction and never exposes its arrays for mutation. Its byte size is
  the sum of real array lengths — that is what the ledger counts.
- **`MemoryLedger`** keeps running totals (payload bytes, payload count,
  bucket count, evictions) updated on every put/replace/evict from the real
  array lengths. No per-section estimate constants anywhere.
- **`SlotHandle`** is a snapshot reference (bucket key + slot index +
  generation). Generation increments whenever a slot is replaced or evicted,
  so a stale handle held across frames is detectable instead of silently
  pointing at new data.

## Eviction policy (own choice)

Byte-budget LRU at **whole-bucket granularity**: each bucket carries a
last-touch tick (monotonic counter, updated on get and put). After a put, if
ledger bytes exceed the budget, evict least-recently-touched buckets until
under budget, skipping (a) the bucket just written and (b) buckets with a
positive pin count. Bucket-granular eviction keeps the bookkeeping O(buckets)
and matches how sections are re-baked in neighbourhoods anyway. Trade-off:
one hot section can keep 63 cold neighbours alive; accepted, buckets are
small. A single payload larger than the whole budget is still stored (the
just-written bucket is exempt) so the renderer degrades to re-baking rather
than never drawing.

Pinning: render code pins a bucket while its payloads are being uploaded/
drawn (`pin`/`unpin` on the vault, counted per bucket), so eviction cannot
pull data mid-draw.

## Thread-safety story

One `ReentrantReadWriteLock` guards the bucket map and slot arrays.
Bake workers take the write lock in `put`/`evict`; the render thread takes
the read lock in `get`, so reads run concurrently with each other. The LRU
tick is an `AtomicLong` per bucket updated under the read lock, which is why
eviction scans ticks instead of using an access-order map (that would force
gets onto the write lock). Payloads are immutable, so a payload reference
obtained under the read lock stays valid after the lock is released.
Ledger counters are `AtomicLong`s, readable lock-free for the perf overlay.

## Why this differs from a typical Sodium-style design

Different bucket geometry (4³ vs larger regions), eviction by measured bytes
with whole-bucket LRU and pin counts rather than region lifetime tied to
render-list membership, generation-checked handles, and a ledger fed by real
array lengths instead of estimated per-section footprints. Names, key
packing, and slot indexing were derived here from the spec and Minecraft
coordinate limits.

## Known gaps

- No persistence to disk; vault is runtime-only (by design for now).
- No compression of payloads; ledger counts raw bytes.
- Eviction scan is O(bucket count) per over-budget put; fine at expected
  scale, revisit if profiling says otherwise.
- `core.SectionAddress` contract: `sx()/sy()/sz()` int accessors and a
  3-int constructor (verified against the landed core file; vault adapted
  from an initial `x()/y()/z()` assumption).
- GPU buffer lifetime is `draw`'s problem; vault stores CPU-side payloads
  only. Pinning is the hand-off contract.
