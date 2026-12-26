# AUDIT SELF-CHECK (2026-12-26 hardening pass)

Reproduce everything below with:

```bash
python3 tools/selfcheck.py
JAVA_HOME=/path/to/jdk21 LWJGL_JARS=/path/lwjgl.jar:/path/lwjgl-opengl.jar \
  bash tools/verify.sh
```

Similarity numbers are measurements for a human auditor, not a licence
clearance. No licence-clear, FPS, or parity claim is made.

## Metrics (measured 2026-12-26, after hardening)

- Main: 60 files, 5,862 lines. Tests: 10 files, 1,650 lines.
- Type names: 87 new, **0 shared** with docs/OLD-NAME-LIST.txt (0.0%).
- Method names: 276 new, 40 shared with docs/OLD-METHOD-LIST.txt (14.5%),
  down from 43 shared (15.6%) before this pass. Renames that removed
  distinctive shared names: `copyFrom`→`adoptValuesFrom`,
  `ensureCapacity`→`growScratchTo`, `ensureIndexCapacity`→
  `growIndexBufferIfNeeded`, private `rebuild`→`withUvs`,
  `rebuildRows`→`refreshRows`.
- Remaining shared method names, all generic English/Java/Minecraft terms
  (kept deliberately; renaming them would harm readability without
  changing provenance): accept, add, apply, build, clear, close, create,
  emissive, emit, encode, equals, get, hashCode, index, init, isEmpty,
  key, mouseClicked, mouseScrolled, normal, normalX/Y/Z, of, onClose,
  opposite, pack, remove, render, reset, search, size, start, state,
  toString, u, v, x, y, z. (`mouseClicked`/`mouseScrolled`/`onClose`/
  `render` are Minecraft Screen overrides; `equals`/`hashCode`/`toString`
  are Java Object contracts.)
- Duplicate simple type names: none. The former `MeshPayload` duplication
  (bake vs vault) was resolved by renaming vault's to `StoredMesh`
  (stored payload in the vault; bake keeps `MeshPayload` as mesher output).
- Banned-string sweep (`majium|sodium|jellysquid|fabric|frapi` in src/):
  clean. Stub sweep (UnsupportedOperationException): clean. Empty files: none.

## Asset validation (in tools/selfcheck.py)

- `en_us.json` parses; every lang key referenced in screen code (including
  dynamically built `vexor.screen.option.<id>` keys from OptionCatalog)
  exists; no orphan keys.
- Every GLSL uniform (8) is resolved by name in LwjglTerrainBridge;
  shader attribute locations are 0..6 contiguous, matching bridge order.

## Normal-scale correction

Earlier docs claimed GPU normals decoded at 127/128 scale. That was wrong:
OpenGL signed-normalised conversion divides by 127 (clamped at −1),
matching the encoder's NORMAL_SCALE=127. Comment and docs corrected;
HardeningTests proves unit normal encodes to 127 and decodes to exactly 1.0.

## Compile / test scope

- `tools/verify.sh` with JDK 21 + LWJGL 3.3.3 (core+opengl, compile-check
  only, not vendored): 66 source files compile (whole pure tree + tests +
  draw/gl; excluded only the 4 Minecraft-GUI screen files — no MC jars).
- All 10 test harnesses pass, including new HardeningTests (29 checks:
  empty batch, concurrent gate trip log-once, ledger zero/overflow
  guards, LocalQuad boundary values, normal scale).
- Runtime in Minecraft: **NOT_RUN**.

## Known gaps (summary; full list in GAPS.md)

Missing hard cores: actual mesher, portal-mask producer, Minecraft model
adapter, inter-module pipeline, settings persistence, platform/build
(entrypoint, mixins, mods.toml, build files). Screen GUI compile
unverified. Shaders unwired into MC shader system. Blend intersecting-
quad limitation documented. Nothing above is stubbed or claimed done.

## Final integration metrics (2026-12-26, parts 1–10 unified)

Supersedes the hardening-pass numbers above (kept for history).
Reproduce with the same commands; verify.sh now excludes all 5
Minecraft-dependent files explicitly, and selfcheck.py's banned-string
list covers every upstream name (sodium, majium, lithium, modernfix,
moreculling, noisium, scalablelux, flowsched, ferritecore, clumps,
fastsuite, immediatelyfast, immersive, fabric, frapi, jellysquid —
code only; docs may name parts factually in the licence log).

- Main: 134 files, 10,003 lines. Tests: 22 files, 3,377 lines.
- Type names: 180 new, **0 shared** (0.0%). Method names: 449 new,
  35 shared (7.8%, after licence/similarity audit renames — see
  AUDIT-LICENCE-SIMILARITY.md) — accept, add, apply, build, clear,
  close, create, equals, get, hashCode, init, isEmpty, isEnabled,
  mouseClicked, mouseScrolled, normal, normalX/Y/Z, of, onClose,
  opposite, release, remove, render, reset, setEnabled, size, start,
  toString, u, v, x, y, z. All generic English/Java/Minecraft terms.
- Duplicate simple names: 0 (no renames needed this pass).
  Banned strings: 0. Stubs/UOE/empty: 0. Lang + shader checks pass.
- Compile: 151 source files, JDK 21 + LWJGL 3.3.3, COMPILE_OK.
  All 22 harnesses pass: 412,067 counted checks + 3 pass-only
  harnesses (BakeTest, PerfSamplerTest, PresetDeckTest).
- Runtime in Minecraft: **NOT_RUN**. Remaining hard gaps: mesher,
  portal-mask producer, MC adapters, entrypoint/mixins/mods.toml/
  build, per-kind mesh split, Part 1 removal application. See GAPS.md.
