# Part 5 — face culling + culling coordinator (design note, written first)

Spec source: Part 5 assignment (behaviour only). No upstream code, names,
constants, config keys, or mixin targets consulted. Package
`com.arzh.vexor.culling` is common-safe (no client classes); sight lives in
client.render.sight, so the coordinator consumes a plain
`SectionVisibility` value produced by an adapter, never sight types directly
in its core decision path (adapter is a separate small type).

## Behaviour to preserve
- A block face fully covered by an opaque neighbour face is not drawn.
- Transparent/partial neighbours do not hide faces they do not fully cover.
- Adjacent identical translucent full blocks hide their shared internal face.
- Unknown neighbour/shape information => draw (fail-open, always).
- Chunk visibility, face culling, entity skipping, and distance culling
  must not conflict: each governs its own domain (section draw / face draw /
  entity render / entity tick) and no domain's "skip" leaks into another,
  except section-hidden also skips entity *render* (never entity tick).

## Own data structure: 4x4 cover mask
Neighbour coverage is a 16-bit mask over a 4x4 grid of the face
(`FaceCoverMask`). 4x4 is derived: Minecraft block models commonly align to
1/16-block steps, so quarter-face cells (4/16) capture slab/stair/fence-post
style partial coverage exactly for axis-aligned shapes coarser than a
quarter block, while staying one int. Finer shapes must report UNKNOWN or a
conservative (under-claiming) mask — under-claiming only costs a drawn face,
over-claiming would hide visible geometry, so producers must round down.
Cull rule: opaque neighbour AND mask == all 16 cells. That is the whole
face rule; no shape tables, no per-block special cases in the judge.

## Coordinator precedence (conflict rules)
1. Gate off, exempt subject, or unknown input in a domain => that domain
   draws/ticks (fail-open per domain, not global).
2. Section HIDDEN (sight) => skip section draw and entity render;
   entity tick is NOT affected by visibility.
3. Face CULL affects only that face.
4. Distance: beyond render limit => skip entity render; tick skipping by
   distance only when explicitly opted in (gameplay-changing, default off,
   never in presets) AND tick advice agrees.
5. Tick advice (Part 3 contract, `EntitySkipAdvice`) governs tick only;
   render advice governs render only. Advice UNKNOWN => do the work.

## Constants derived
- Cover grid 4x4: above. Full mask = (1<<16)-1 by construction.
- Distance limits derive from render distance in sections x 16 blocks
  (Minecraft section size); tick distance limit defaults to disabled (-1
  sentinel documented), opt-in value must exceed render limit.
- No other magic numbers; counters are plain longs.

## Gaps
No Minecraft adapter (nothing produces NeighbourCover from block states
yet), no mesher integration, Part 3 tick contracts not present in tree yet
(coordinator defines the advice contract it consumes), runtime NOT_RUN.
