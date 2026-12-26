# blend — transparency ordering (design note, 2026-12-26)

## Behaviour needed

Translucent quads must be drawn far-to-near so alpha blending composites
correctly. The order only needs to be right at draw time for the current
camera; it goes stale as the camera moves or turns, so we need a policy for
when to re-sort. Sorting runs on the render thread path, so it must be
predictably cheap: no input-dependent blowup, minimal allocation.

## Design chosen

One depth key per quad: the signed distance of the quad's centroid from the
camera, projected onto the camera forward axis. Quads are ordered by that key,
descending (far first), with a stable LSD radix sort over the key bits —
4 passes of 8 bits, O(n) time, O(n) scratch, no comparisons, no recursion.

Coordinate handling: a quad key stores its section address and its
model-local centroid separately (per the coordinate rule in ARCHITECTURE.md).
The depth scalar is computed as
`(sectionOrigin - cameraPos)·forward + localCentroid·forward`, i.e. the
origin participates only in this scalar projection; vertex coordinates are
never touched here. Applying origin to geometry remains solely
`draw.SectionTransform`'s job.

Stability matters: quads at equal depth (e.g. coplanar panes in one section)
keep their input order every re-sort, so the image does not flicker between
frames when nothing relevant changed.

## Why this differs from a Sodium-style design

The well-known approach in that family is geometric: build a BSP tree over
quad planes (splitting quads at intersections) or a visibility graph with
topological ordering, so even intersecting translucent geometry orders
correctly. This design deliberately does none of that:

- No tree, no graph, no quad splitting, no per-quad plane data.
- One scalar per quad; ordering is a plain numeric sort.
- Data structures are flat arrays (keys + index permutation), reused across
  sorts by a sorter instance.
- Re-sort policy is a simple pose-delta check (below), not per-quad
  trigger volumes.

Trade-off, stated plainly: **intersecting translucent quads can blend in the
wrong order.** Two crossing glass/water quads each have one centroid depth;
whichever centroid is nearer draws last, so part of the farther quad may
composite over part of the nearer one. The same applies to very large quads
whose depth varies a lot across their surface, and to nested translucent
boxes viewed at an angle. In exchange: O(n) always, tiny constant factor,
no pathological cases, no extra geometry, deterministic output. For typical
block-sized translucent faces (water surfaces, glass, ice, leaves overlays)
centroid ordering is visually correct except at actual intersections.

## Re-sort trigger policy and constant derivation

`ResortPolicy` remembers the pose of the last sort and reports a re-sort is
due when any of these holds:

1. The camera entered a different section (16-block cell, a Minecraft
   constant) than at the last sort. Section membership is the natural
   granularity at which the set of nearby translucent sections changes.
2. The camera turned past an angle derived from an error budget: we accept
   depth-key error up to E = 0.5 block (half a block — less than the spacing
   between distinct block faces, so flips are confined to quads whose true
   depths are within half a block) at a reference distance of one section
   (16 blocks). Rotating the forward axis by θ changes a key at distance d
   by at most d·sinθ, so θ_max = asin(E / 16) = asin(0.03125) ≈ 1.79°.
   Beyond one section the same angle permits proportionally more key error,
   accepted because distant translucent detail subtends fewer pixels and
   order flips there are correspondingly less visible.
3. The camera drifted more than a quarter section (4 blocks) from the last
   sort position without crossing a section boundary. Translation by t
   changes any key by at most |t|; bounding drift at 4 blocks bounds that
   error while avoiding a re-sort for every small step. This is the loosest
   of the three bounds and the main tuning knob.

All three constants are computed in code from the named parameters above
(error budget, section size, drift fraction), not written as bare literals.

## Known gaps

- Intersecting / large / nested translucent quads: wrong order possible
  (documented above; accepted trade-off, not a bug to fix silently).
- Centroid depth only; no per-vertex or per-fragment ordering.
- The policy is pose-based only: if quad geometry itself changes (section
  re-baked), the caller must force a re-sort via `ResortPolicy.reset()`.
- Not yet wired to bake/draw: this part defines and tests the ordering
  core; integration is a later part's job (see GAPS.md, maintained by the
  parent).
