# Part 3 — entity tick/render skipping (behaviour + design)

Date: 2026-12-26. Spec source: Part 3 assignment (behaviour only).
Reference consulted: none for code/names/constants. Name collisions checked
against `docs/OLD-NAME-LIST.txt` only.

## Behaviour

Inputs per entity, supplied by a future Minecraft adapter as plain facts:
stable entity id, squared distance to the nearest relevant viewer, current
game tick, tick of last damage, and exemption flags. Output: one decision —
run tick+render, skip tick, skip render, or skip both this tick.

Rules, in order:
1. **Opt-in, default OFF.** With the gate off, every entity runs. This is a
   gameplay-changing throttle, so it is never enabled by presets
   (Fastest/Balanced/Best Video must not touch it).
2. **Exemptions always run**, regardless of distance or budget: players,
   boss-class entities, named entities, leashed entities, entities riding
   or carrying a passenger (in-vehicle), and entities hurt recently
   (within the hurt window below). Exempt entities do not consume budget.
3. **Near entities always run** (inside the near radius).
4. **Distance bands stagger ticks**: farther bands run on a longer period,
   phase-offset by a hash of the entity id so a whole band does not wake on
   the same tick.
5. **Per-tick run budget**: once the budget of non-exempt entity ticks for
   this game tick is spent, further non-exempt entities skip this tick
   (they are reconsidered next tick; staggering makes starvation unlikely
   but the budget is a hard cap, documented as such).
6. **Render skipping** is separate and farther out than tick staggering:
   beyond the render-skip radius, rendering is skipped even on ticks where
   the entity ticks. Exempt and near entities always render.
7. **Fail-open**: any exception in decision logic, invalid facts (NaN or
   negative distance), or a tripped gate means "run everything", logged via
   counters, never an exception into the game loop.

Edge cases: distance exactly on a band boundary belongs to the nearer band
(inclusive); hurt exactly at window edge is still exempt; tick counter
wrapping is handled by using tick differences and modulo on non-negative
values only; unknown/new entity ids hash deterministically.

## Constants, derived

- Near radius 32 blocks = 2 chunks (chunk = 16 blocks, a Minecraft
  constant). Inside 2 chunks, interaction/combat/AI visibility is assumed;
  no skipping is defensible there.
- Bands at 32 / 64 / 96 blocks (2/4/6 chunks) with tick periods 1/2/4/8.
  Periods are powers of two so phases nest: a period-8 entity's run ticks
  are a subset of a period-4 entity's, which keeps wake-ups spread by the
  id hash rather than synchronised. Worst-case added latency at the far
  band is 7 ticks = 0.35 s at 20 ticks/s — acceptable only because this is
  opt-in and far away; documented, not hidden.
- Render-skip radius 96 blocks = 6 chunks, aligned with the far band:
  beyond it an entity is a few pixels at typical FOV; still opt-in.
- Hurt window 100 ticks = 5 s at 20 ticks/s: long enough to cover a combat
  exchange and knockback recovery, short enough to re-enter throttling.
- Default run budget 512 non-exempt entity ticks per game tick: a round
  power of two, deliberately generous (a safety valve against pathological
  entity counts, not the primary mechanism — bands do the work). Caller
  may set any positive value; 0 or negative is rejected, not silently
  treated as "skip everything".

## Design / why it differs from an upstream-style design

One coordinator object owns gate, bands, budget and counters; decisions are
a pure function of (facts, tick) plus budget state. No per-entity mutable
state is stored (phase comes from id hash), so there is no entity-keyed map
to leak, clean up on unload, or desynchronise. Exemptions are data (flags
on the facts record), evaluated before distance/budget, so the exemption
guarantee is structural rather than a chain of early returns scattered
through tick code. The Minecraft-facing adapter (future part) only fills in
facts and obeys the decision; all policy is unit-testable without the game.

## Gaps

- No Minecraft adapter: nothing supplies facts or obeys decisions yet.
- Budget is first-come within a tick (adapter order); no nearest-first
  sorting in this part — documented, adapter may sort.
- Render skipping has no occlusion/visibility input; distance only.
- Runtime NOT_RUN in Minecraft. No FPS/parity claim.
