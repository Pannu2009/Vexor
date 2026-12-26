# LICENCE + SIMILARITY AUDIT (2026-12-26, pre-share)

Scope: this tree (`vexor-original`, unified Parts 1–10) audited before
sharing. Method: `tools/selfcheck.py`, `tools/verify.sh`, banned-string
sweep over `src/` (code, lang JSON, shaders), licence/provenance/gaps
cross-read. Upstream code was not consulted for this audit; only the
old-tree identifier lists (`docs/OLD-NAME-LIST.txt`,
`docs/OLD-METHOD-LIST.txt`) were used for collision measurement.

**Similarity percentages are measurements, not legal clearance. No
licence-clear claim is made.** Credits come off only after a part is
shipped in the Majium tree and verified there; nothing in this audit
removes any credit.

## Per-licence audit

| Area | Licence | In this tree | Credit | Finding |
|---|---|---|---|---|
| Sodium renderer/settings (Part 8) | PolyForm Shield 1.0.0 | original renderer + host wiring; no upstream code/names/strings (sweep clean); 32-byte own vertex format, 4×4×4 buckets | Kept in LICENCE-LOG | status correct; mesher/portal/platform still missing, so not shipped |
| Lithium (Part 7) | LGPL | own logic cores, sweep clean | Kept | correct; no MC adapter, not shipped |
| ModernFix (Part 6) | LGPL | own memory/startup modules | Kept | correct; no adapters |
| ImmediatelyFast (Part 4) | LGPL | own textbatch core; MC adapter compile-unverified | Kept | correct |
| Noisium (Part 2) | LGPL | own world noise; identical-output vs own evaluation only | Kept | correct; vanilla-value equivalence undecided (GAPS) |
| ScalableLux (Part 1) | LGPL-3.0-only | absent; removal proof in docs/part1/ | Kept until deletion applied to shipped tree + grep passes | correct |
| MoreCulling (Part 5) | GPL | own face judge + coordinator | Kept | correct; no adapter |
| Immersive Optimization (Part 3) | GPL | own tick coordinator, opt-in default-off | Kept | correct; no adapter |
| FerriteCore / Clumps / FastSuite / AI Improvements / AllTheLeaks (Part 9) | MIT | own pure-logic cores; no upstream code in this tree | Kept in Majium (notices required while present there) | correct |
| FlowSched (Part 1) | MIT | absent; dead with ScalableLux | Kept until code deletion ships | correct |
| Fabric API bits | Apache-2.0 | none in this tree; headers in Majium untouched | Kept, never stripped | correct |
| RxJava (FlowSched dependency) | Apache-2.0 | absent here; shaded in Majium | Kept while dependency ships there | correct |
| EntityCulling / BadOptimizations / Sodium Extra / Chloride / Ksyxis (Part 10) | claimed own in Majium | own pure-logic cores, upstream names absent from code | Kept until shipped + verified | correct; own-code claim in Majium itself not re-audited here — DERIVATIVE-UNCERTAIN for the Majium-side claim |
| Saturn | — | skipped by instruction | n/a | correct |

Banned-string sweep (sodium, majium, lithium, modernfix, moreculling,
noisium, scalablelux, flowsched, ferritecore, clumps, fastsuite,
immediatelyfast, immersive, fabric, frapi, rxjava, reactivex,
jellysquid and author handles) over `src/`: **zero hits**. No
copyright/licence headers in `src/` (none present, none stripped —
this tree contains no third-party code). Upstream names appear only
factually in docs (LICENCE-LOG/PROVENANCE/GAPS/design notes).

## Similarity metrics, before → after this audit

- Type names: 180 new, **0 shared** (0.0%) — unchanged.
- Method names: 446 new / 46 shared (10.3%) → **449 new / 35 shared
  (7.8%)**. (Denominator rose because one shared name, `emit`, split
  into two distinct own names.)
- Duplicate simple type names: 0. Stubs/UOE/empty files: 0.

Renames applied this audit (context-specific shared names replaced by
clearer own names; call sites + tests updated):
`SkipSettings.defaults`→`disabledByDefault`,
`SurfacePaint.emissive`→`selfLit`,
`ModelBridge.emit`→`submitQuadsTo`,
`MinecraftTextAdapter.emit` (private)→`writeGlyphQuad`,
`QuadVertexLayout.encode`→`writeVertexBytes`,
`UploadRing.Slot.index`→`slotPosition`, `.state`→`slotState`,
`BakeTicket.state`→`ticketState`, `ConfigStore.load`→`readConfig`,
`RecipeIndex.lookup`→`resolveRecipe`, `SurfacePaint.pack`→`packToLong`,
`StateKeyPacker.pack`→`packFields`, `OptionCatalog.search`→`filterOptions`,
`VaultBucket.key`→`bucketKey`.

Remaining 35 shared names, each generic/Java/Minecraft-standard and
kept deliberately (renaming standard terms would game the metric, not
reduce real similarity): accept, add, apply (functional interfaces);
build, create, of (factory idiom); clear, close, get, isEmpty, remove,
size (collection idiom); equals, hashCode, toString (Object);
init, render, mouseClicked, mouseScrolled, onClose (Minecraft Screen
API surface); isEnabled, setEnabled, reset, start (gate/lifecycle
idiom); release (pool idiom); normal, normalX/Y/Z, u, v, x, y, z
(geometry terms); opposite (direction term, cf. Minecraft Direction).

Constants spot-check: vertex stride 32 bytes with own offsets
(0/8/16/20/24/28), vault buckets 4×4×4, memo 8192 slots, text batch
capacity 2048, tick bands 32/64/96 — each derived/justified in its
design note or code; none matches the audited old 20-byte vertex
format or its offsets.

## Doc inconsistencies found and fixed

- GAPS.md Part 5: "tick part not yet in tree" was stale (Part 3 is in
  tree; advice wiring is the actual gap) — corrected.
- GAPS.md Part 7: "config-layer enforcement not yet written" updated
  for Part 8 throttle-namespace/preset assertion; TickDistanceGate
  binding still missing — corrected, gap retained.
- README.md / AUDIT-SELFCHECK.md / PROVENANCE.md metrics updated to
  post-rename 449/35 (7.8%).

## Uncertain areas (DERIVATIVE-UNCERTAIN)

- Screen GUI + textbatch MC adapter: compile-unverified against real
  1.21.1 mappings (5 files excluded in verify.sh); API-fit uncertainty,
  not copied content.
- Part 10 "claimed own in Majium" status: Majium-side code not
  re-audited in this pass.
- Behavioural equivalence in game is unproven for every part: pure
  cores tested, Minecraft adapters/wiring largely missing.

## Compile / test / runtime

- Compile: JDK 21, 151 source files (pure tree + tests + draw/gl vs
  LWJGL 3.3.3 compile-check jars), 5 MC-dependent files excluded
  explicitly. `tools/verify.sh` → VERIFY_OK after renames; all 22
  harnesses pass; selfcheck ALL HARD CHECKS PASS.
- Runtime in Minecraft: **NOT_RUN**.
- **Renames changed code: the unified zip must be rebuilt before
  sharing** (the pre-audit zip contains the old method names and
  pre-audit metrics).
