# bake — worker meshing orchestration (design note, 2026-12-26)

Spec source: behaviour spec item 1 in the rebuild request + ARCHITECTURE.md.
No Sodium/Majium/old-vexor code consulted. Only `docs/OLD-NAME-LIST.txt`
(type identifiers) was checked for name collisions; none of the names below
appear in it.

## Behaviour

Sections that need (re)meshing are submitted as bake requests. A small pool of
worker threads ("crew") pulls requests nearest-first, runs a caller-supplied
mesher over an immutable snapshot, and delivers exactly one outcome per
accepted request: meshed payload, cancelled, or fail-open-to-vanilla. A block
change signals the containing section plus the neighbours whose border faces
it can affect. Nothing in bake touches Minecraft types; the mesher and the
snapshot are interfaces defined here, implemented by platform/core code later.

## Data structures and why

- **Bounded priority queue with duplicate coalescing** (`BakeQueue`).
  A `PriorityQueue` ordered by squared distance to a camera anchor (squared,
  so no sqrt per comparison; ordering is identical), plus a `HashMap` from
  section to its queued entry. Submitting a section that is already queued
  does not enqueue a second job: it refreshes the existing entry's distance
  and returns the same ticket (coalescing). This matters because neighbour
  signals and chunk-load events routinely request the same section many times
  before a worker reaches it; meshing it once with the newest snapshot is
  always at least as correct. When the queue is full and the section is new,
  submission is rejected with an empty result — the caller keeps the section
  on vanilla rendering and may retry next frame. Rejecting (rather than
  blocking the render thread or growing without bound) is the fail-open
  choice: a full queue means workers are behind, and stale queued work is
  worth less than a responsive frame.
  - Capacity derivation: default 1024 entries. A render distance of 16 chunks
    is a 33×33 column area; with ~24 sections per column that is ~26k
    sections, but only a small frontier changes per frame. 1024 pending
    sections at a conservative ~0.5 ms mesh time across 4 workers is ~128 ms
    of backlog — already more than a frame budget should queue. Larger
    capacities only add staleness. Configurable via constructor.
- **Ticket as the cancellation handle** (`BakeTicket`). Each accepted request
  owns a ticket with an atomic state (QUEUED → RUNNING → DONE / CANCELLED /
  FAILED). Cancellation is cooperative: cancelling a queued ticket removes
  it from the queue so it is never meshed or delivered as a success;
  cancelling a running ticket sets a flag the mesher can poll through the
  snapshot, and its result is discarded on completion. Delivery is
  exactly-once: the worker that wins the state transition delivers.
- **Crew lifecycle** (`BakeCrew`). Fixed pool of daemon worker threads.
  Thread count derivation: `clamp(availableProcessors - 2, 1, 8)` — reserve
  roughly one core for the render thread and one for the integrated
  server/OS, cap at 8 because meshing is memory-bandwidth bound and more
  threads mostly contend on snapshot reads. Explicit count is configurable.
  `start()`/`shutdown()` are idempotent; shutdown cancels queued work,
  lets running jobs finish or be discarded, and joins workers with a
  bounded wait. Workers catch `Throwable` from the mesher (including
  `Error`s such as OOM in a single section mesh) and convert it to a
  fail-open outcome; the pool itself never dies from a mesher bug.
- **Neighbour invalidation** (`NeighborSignal`). A change at a block position
  affects its own section always. It affects a face-neighbour section only
  when the block sits on that border (local coordinate 0 or 15 on that
  axis), because only border blocks change faces drawn by the neighbour.
  Edge/corner neighbours are included when the block is on two/three borders
  at once (their corner faces can change). So a signal expands to 1, 2, 4,
  or 8 sections — never the full 27 — and each is submitted through the
  same coalescing queue, so overlapping signals collapse.
- **Outcome type** (`BakeOutcome`). Sealed result: `Meshed(payload)`,
  `Cancelled`, `VanillaFallback(reason)`. Fail-open is a first-class outcome,
  not an exception crossing threads: the render side marks that section for
  vanilla drawing and may re-request later.

## Interfaces defined here (implemented elsewhere)

- `SectionMesher` — functional interface: snapshot in, `MeshPayload` out,
  may throw. Polls `snapshot.cancellationRequested()` in long loops.
- `SectionSnapshot` — minimal read view: section reference, block-state id
  lookup by local coordinates, cancellation flag. Deliberately id-based so
  bake needs no Minecraft types; platform code maps ids to real states.
- `MeshPayload` — opaque holder for mesher output (byte buffers per surface
  kind are draw's concern; bake just carries it). Model-local coordinates
  only, per the architecture coordinate rule; bake never sees an origin.

## Differences from a typical Sodium-style design

Names, module shape, queue policy (coalesce-by-section + reject-when-full
instead of unbounded/lane-based queues), neighbour expansion rule
(border-only, max 8), ticket state machine, and thread-count derivation are
all defined in this note from the behaviour spec. No constants were copied;
the two numeric defaults (1024 queue, ≤8 threads) are derived above.

## Known gaps

- TODO: no snapshot implementation (platform/core must supply one backed by
  real chunk data); bake is orchestration only.
- TODO: no reprioritisation sweep when the camera moves far (queued entries
  keep submit-time distance unless resubmitted/coalesced).
- TODO: outcome delivery thread is the worker thread; render-side handoff
  (upload on render thread) belongs to draw/platform.
- Not compiled against Minecraft; pure-Java core only. Runtime: NOT_RUN.
