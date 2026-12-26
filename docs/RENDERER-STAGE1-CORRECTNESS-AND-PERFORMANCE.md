# VEXOR Lane 5 — Renderer Stage 1: Visual Correctness Tests + Performance Acceptance

Status: **specification only. Every test below is `NOT_RUN`.** No VEXOR build,
no benchmark result, and no performance claim exists yet. This lane defines
how Stage 1 will be judged before anyone is allowed to say it works.

Scope: Minecraft 1.21.1, NeoForge, Java 21. Low-end first (Acer A115-31
class: 2 cores, 3.6 GiB usable RAM, heap `-Xmx1536m`).

Companion docs: `vexor-architecture/VEXOR-ARCHITECTURE.md` (S1 definition),
`vexor-architecture/VEXOR-ROADMAP.md` (Gate M5a),
`vexor-benchmark/docs/regression-and-stats.md` (statistics, verdicts,
invalid-run codes — this lane reuses its rules, it does not replace them),
`vexor-benchmark/docs/compatibility.md` (scenes S1–S10, profiles P0–P4),
`vexor-benchmark/TEST-INVENTORY.md` (`VEX-REN-001…012`).

---

## 1. What Stage 1 is, and what "correct" therefore means

Stage 1 is **vanilla-preserving scheduling only**: dirty-section coalescing,
rebuild priority + ageing, frame/upload budgets, 1 builder thread on 2 cores,
diagnostics. **Vanilla still meshes every section.** VEXOR S1 decides *when*
and *in what order* vanilla rebuilds happen; it does not decide *what* the
mesh contains.

That fixes the correctness contract in one sentence:

> **After the queue settles, the picture must be identical to vanilla's.
> Before it settles, staleness must be bounded, near-field-first, and never
> permanent.**

Every S1 visual bug is therefore a scheduling bug, and the failure modes to
hunt are specific:

| Failure mode | What the player sees |
|---|---|
| Lost dirty flag | Block placed/removed never appears (ghost block / invisible block) until F3+A |
| Coalescing keeps stale state | Section rebuilds to an older state than the world; final edit missing |
| Dirty during rebuild dropped | Edit made while section was meshing is lost (classic lost-update race) |
| Starvation (no ageing) | Far/low-priority sections never rebuild under continuous near-field churn; permanent holes at distance |
| Budget too tight / no progress guarantee | Queue never drains; world slowly goes stale everywhere |
| Budget too loose | No stutter benefit; S1 is overhead with a logo |
| Priority inversion | Player's own block edit waits behind distant terrain; edits feel laggy |
| Unload/reload race | Rebuild lands for an unloaded section, or a reloaded section keeps a pre-unload mesh |
| Neighbour invalidation missed | Block on a section border updates one side only; seam / wrong face culling at the border |
| Overflow drops work silently | Burst (TNT, fluid, piston farm) exceeds queue bound and sections are forgotten |
| Worker exception swallowed | One bad section poisons the queue; everything behind it stalls |

A test that cannot produce one of these failures is not an S1 test. Pretty
screenshots of a settled world prove almost nothing about S1 — vanilla did
the meshing. The tests below therefore stress *transitions*: edits, bursts,
teleports, distance changes, reloads, and races.

### 1.1 Settle condition (used by every visual test)

A scene is **settled** when all of: dirty queue empty, no rebuild in flight,
no upload pending, and 30 consecutive frames with zero section rebuilds.
Diagnostics must expose queue depth / in-flight / oldest-dirty age so settle
is measured, not guessed by waiting "a few seconds". Screenshots taken
before settle are transient evidence (§3.3), never golden comparisons.

---

## 2. Test layers

| Layer | What | Runs where |
|---|---|---|
| L1 Unit | Scheduler logic in pure Java: coalescing, priority, ageing, budgets, bounds, cancellation | CI, no Minecraft |
| L2 GameTest / scripted | Real block edits in a test world, assert dirty→visible behaviour and counters | Dev client / GameTest |
| L3 Golden scenes | Fixed-pose screenshots vs vanilla reference after settle (S1–S10) | Ajay's laptop, manual + pixel diff |
| L4 Transient capture | Frame sequence / video during churn; measure staleness, holes, ghosting | Ajay's laptop |
| L5 Soak | 30 min mixed loop; leak/starvation/degradation check | Ajay's laptop |

No layer substitutes for another. L1 passing does not make L3 optional;
L3 passing once does not retire L4, because S1 bugs live in transitions.

---

## 3. Visual correctness tests

### 3.1 L1 — Scheduler unit tests (all must pass in CI)

| ID | Test | Pass condition |
|---|---|---|
| S1-U01 | 100 dirty marks on one section before a frame | Exactly 1 rebuild scheduled; it reads latest world state |
| S1-U02 | Dirty mark arrives while that section is rebuilding | Section re-queued exactly once after rebuild; second rebuild happens |
| S1-U03 | Continuous stream of high-priority dirties + 1 low-priority dirty | Ageing promotes the low one; it rebuilds within the stated age bound (test asserts the bound, §5.3) |
| S1-U04 | Frame budget smaller than one rebuild's cost | Progress guarantee: at least 1 rebuild (or the minimum upload quantum) per frame; queue still drains |
| S1-U05 | Upload budget enforcement | Uploads per frame never exceed budget + 1 quantum; deferred uploads are not dropped |
| S1-U06 | Queue bound exceeded by burst | No silent loss: overflow coalesces / sets a full-reload flag for the affected area; counter `overflow_events` increments; every section eventually rebuilds or is covered by the reload |
| S1-U07 | Section unloaded while dirty / while rebuilding | Work cancelled or discarded safely; no upload for unloaded section; reload of same section starts clean |
| S1-U08 | Dimension change / world unload with non-empty queue | Queue cleared, workers idle, no cross-dimension rebuild, retained memory returns to baseline |
| S1-U09 | Rebuild throws exception | Section falls back (vanilla immediate rebuild or bounded retry with reason code); queue behind it keeps moving; error logged once, not spammed per frame |
| S1-U10 | Priority ordering | Player-edit / near-field dirties rebuild before far terrain dirties submitted earlier (subject to ageing bound) |
| S1-U11 | Kill switch off | Scheduling path is vanilla's; zero VEXOR queue activity in counters |
| S1-U12 | Bad config values (budget 0, negative, huge) | Clamped to safe defaults + log; never crash, never zero-progress |

### 3.2 L3 — Golden scenes after settle (pixel identity vs vanilla)

Method, per scene: same world snapshot, teleport to recorded pose
(coordinates + yaw/pitch), locked time/weather, identical settings, wait for
settle (§1.1), screenshot. Reference is the **vanilla config** (§6.1) in the
same session. Dynamic content (animated textures, water, particles, entity
motion) is masked or frozen; everything else must match.

Pass bar for S1 is stricter than for a mesher, because vanilla meshed both
pictures:

- **≥ 99.9% of unmasked pixels exactly equal**, and
- **no contiguous differing blob** larger than 64 px outside masked regions
  (a blob is a wrong/missing face, not noise), and
- human side-by-side review of every pair — pixel diff assists, human decides,
- two captures seconds apart in a static scene are identical (no flicker).

Any missing/black/stretched section, ghost block, or wrong lighting after
settle is a **blocker**, severity equal to a crash. It also voids any
performance number from that config × scenario (§6.3).

| ID | Scene (maps to) | What it catches in S1 |
|---|---|---|
| S1-V01 | Open terrain, long view, water/trees (S1, REN-002) | Missing sections, biome tint, water surface |
| S1-V02 | Dense base: block entities, chests, machines, pipes (S2) | BE sections stale after edits, z-fighting |
| S1-V03 | Create contraption in motion — bearing, belts, shafts (S3) | Contraption sections frozen/ghosted after assemble/disassemble. If Create is absent from the pinned ATM10 Lite manifest: `NOT_RUN` "not in pinned pack" + standalone NeoForge+Create test; never assumed |
| S1-V04 | Glass / stained glass / ice / leaves / portal (S4, REN-003) | Cutout/translucent sections not rebuilt after neighbour change; leaf mode (fast/fancy) honoured |
| S1-V05 | Fluid tank + flowing water/lava, then stop the flow (REN-004) | Fluid sections stale at final state; falling-fluid faces left behind |
| S1-V06 | Entities, item frames, paintings, dropped items (S6) | S1 must not touch entity rendering; anything missing here is a regression by definition |
| S1-V07 | Cave + dark interior, torches placed/removed (S7, REN-011) | Light-change dirties lost → permanently dark/bright faces |
| S1-V08 | Chunk-border pose, look along border (S10) | Border seam from missed neighbour invalidation |
| S1-V09 | Nether + End poses (S9) | Dimension-specific fog/light after dimension switch |
| S1-V10 | GUI: inventory, machine GUI, recipe overlay (S8) | S1 must be invisible in GUI; any diff is out-of-scope breakage |
| S1-V11 | ATM10 Lite supported config (P4), S1/S2 poses in pack world | The Gate M5a scene: **zero invisible sections** in a 230-mod pack |
| S1-V12 | Same pose, graphics Fast ↔ Fancy toggle, then settle | Toggle dirties everything; final picture matches vanilla at same setting |

### 3.3 L4 — Transient tests (during churn, before settle)

These measure the only thing S1 is allowed to change: *how the picture
arrives*. Capture frame sequences (or video + counters) and assert bounds.

| ID | Scenario | Pass condition |
|---|---|---|
| S1-T01 | Player places/removes blocks in view, one at a time | Edit visible next frame in ≥ 99% of trials; never > 100 ms. Player edits are never budget-delayed behind terrain |
| S1-T02 | Burst: TNT / `/fill` 32³ / piston farm firing | Near field (≤ 2 chunks) correct ≤ 250 ms p99; whole burst area correct ≤ 2 s; zero sections still stale at settle+1 s |
| S1-T03 | Fluid release into channels, let it settle | No fluid face frozen mid-flow after settle; final layout matches vanilla screenshot (V05) |
| S1-T04 | Teleport to ungenerated-feeling distant area (pre-generated snapshot), render distance 12 | No near-field hole persisting > 1 s (REN-007 bar); time-to-settled recorded for §5; terrain fills near→far, not random/far-first |
| S1-T05 | Fast flight straight line, 3 min, RD 12 (REN-007) | No hole > 1 s in near field; no section stuck unmeshed; end pose matches golden |
| S1-T06 | Render distance 4→16→4→16 stationary (REN-009) | Final view matches golden at 16; no permanently missing/duplicated sections; time-to-settled per step recorded |
| S1-T07 | F3+A (reload chunks) | Full rebuild completes; picture matches golden; queue drains to zero, no double-rebuild storm in counters |
| S1-T08 | Resource-pack reload / F3+T | No stale-texture sections after settle; matches golden |
| S1-T09 | Block edit exactly on section border (all 6 faces + edges/corners) | Both neighbour sections update; no seam, no wrong culled face, at settle and within T01 latency |
| S1-T10 | Continuous churn in near field for 60 s (redstone clock + fluid) while a far section is dirtied once | Far section still rebuilds within ageing bound (§5.3) — starvation test in-game, mirrors U03 |
| S1-T11 | Dimension switch overworld→nether→overworld, edit blocks in each | No cross-dimension stale mesh; return pose matches golden |
| S1-T12 | Death/respawn, sleep/wake, window resize + fullscreen toggle | No stuck queue, no stale sections after settle |
| S1-T13 | Kill switch toggled off (restart if labelled restart-only), repeat T02 | Behaviour is vanilla's; counters show zero VEXOR scheduling |

### 3.4 L5 — Soak

| ID | Scenario | Pass condition |
|---|---|---|
| S1-S01 | 30 min mixed camera loop + periodic edits/teleports, RD 12 (REN-012) | End screenshot = start screenshot at same pose; queue depth returns to 0 at every settle; no growth in retained memory / queue capacity; frame-time p95 drift first-5 vs last-5 min within noise floor; zero lost-dirty events |

---

## 4. Diagnostics required before any test counts

S1 ships counters or the tests above are unfalsifiable. Minimum, exposed in
debug overlay / log dump: dirty marks received, coalesced count, rebuilds
scheduled/completed/cancelled, queue depth now + max, oldest dirty age now +
max, uploads per frame + bytes, budget overruns, overflow events, fallback
reason codes, builder thread count. A run without counters recorded is
`INVALID_HARNESS`, however good it looked.

---

## 5. Performance acceptance criteria

### 5.1 The honest expectation for S1

S1 does not change meshing cost or draw cost. In a **settled, static scene**
the correct result is **parity with vanilla** — median frame time within
noise. A large steady-state FPS gain from S1 alone is not a triumph; it is
evidence something is not being drawn or settings drifted, and it triggers
the correctness/workload-parity investigation (§6.3) before any claim.

S1 earns its keep in **churn**: fewer/smaller stutter frames while sections
rebuild, bounded edit latency, and time-to-settled no worse than vanilla.
Acceptance is therefore split into a *pass gate* (must hold to ship S1) and
a *claim gate* (must hold to advertise a gain). Passing without a claimable
gain is a legitimate outcome for a foundation stage; claiming a gain that
is inside noise is not.

### 5.2 Pass gate (Gate M5a, all required)

Measured per §6 protocol (R ≥ 5 valid runs, interleaved, frame time primary,
verdicts per regression-and-stats §4.3):

1. **Correctness:** all L1 tests pass in CI; L3 golden scenes pass including
   ATM10 Lite P4 (S1-V11, zero invisible sections); L4 bounds hold; soak clean.
2. **Steady-state non-regression vs vanilla:** median frame time verdict is
   NO MEASURABLE DIFFERENCE or better (within ±2%, or CI-based equivalence:
   95% CI upper bound ≤ +2%); p95/p99 not WATCH-or-worse (≤ +3% screening
   band; ≥ +10% with CI excluding 0 is REGRESSION and blocks).
3. **Churn non-regression:** in T02/T04/T05/T06 workloads, p99 frame time and
   stutter count (frames > 2× median, and > 50 ms, per minute) not worse
   than vanilla by the tail bands above; **time-to-settled no worse than
   vanilla + 10%** (median of runs) — budgets must not buy smoothness by
   leaving the world stale.
4. **Edit latency:** T01 bound holds (next frame ≥ 99%, never > 100 ms).
5. **Resource bounds:** 1 builder thread on 2 cores; queue/coalescing memory
   bounded by loaded sections and freed on unload (U07/U08, S01); no swap
   growth; heap and GC within secondary-metric bands (WATCH > +10%,
   REGRESSION > +25%).
6. **Fail-open:** kill switch restores vanilla behaviour (U11/T13); worker
   exception degrades one section, never the queue (U09).

### 5.3 Staleness bounds (the numbers U03/T10 assert)

Under sustained churn on the low-end target: near-field (≤ 2 chunks)
dirty→visible ≤ 250 ms p99; any dirty section visible ≤ 5 s worst case
(ageing guarantee), even if it is far and low priority. If hardware cannot
hold 5 s in the T10 scenario, the bound is re-set *before* the run with the
reason recorded — never widened after a red result to make it green.

### 5.4 Claim gate (only if a gain is advertised)

- Churn claim: ≥ 10% better p99 frame time **or** ≥ 25% fewer stutter
  frames/min **or** ≥ 10% faster time-to-settled vs vanilla in a named
  churn workload, 95% CI excluding 0, correctness green on both sides.
- Steady-state claim: not available to S1 alone (§5.1). If steady numbers
  move ≥ 5%, find out why before publishing anything.
- Wording follows regression-and-stats §4.5: scenario, machine, frame times
  with spread, R. No bare "+N FPS", no FPS-basis percentages.

---

## 6. Benchmark protocol: vanilla vs VEXOR S1 vs Majium Build 42

### 6.1 The three configurations

| Config | Definition | Question it answers |
|---|---|---|
| **Vanilla** | NeoForge 1.21.1, no VEXOR, no Majium, no other optimizer. In ATM10 Lite: pack minus removal list (P4 base), no VEXOR — labelled "pack-vanilla", never just "vanilla" | Is S1 correct, and does it help or hurt vs the thing it schedules? **Primary baseline for S1.** |
| **VEXOR S1** | Same + VEXOR jar with **only Renderer S1 enabled**; every other VEXOR module off | Isolates S1. A whole-VEXOR run cannot attribute anything to the renderer |
| **Majium Build 42** | Majium 0.7.9-shahid, shahid-build-42, exact jar SHA-256 pinned, never patched | Did the rebuild keep what Majium did? Parity reference — with the invalid-baseline rule below |

Identity pinning per regression-and-stats §3.4 (jar hashes, mod list hash,
config hashes, world snapshot, settings, JVM, machine) applies to all three.
Settings must be **identical**, including render/simulation distance and
graphics mode: Majium presets (Best FPS etc.) change render distance and
more, so a preset-on Majium run vs preset-off VEXOR is
`INVALID_SETTINGS_DRIFT`, not a comparison. Either presets off everywhere,
or the exact same effective settings everywhere, recorded.

### 6.2 The honest Build 42 rule: `INVALID_BASELINE`

Build 42 declares `sodium`/`indium` in metadata only, with no Sodium
classes, and in ATM10 Lite its chunk rendering was observed broken —
invisible chunks — at roughly 45 FPS average. **That 45 FPS is not a
baseline. It is the speed of not drawing the world.**

Therefore, per scenario:

- **Where Build 42 fails the correctness gate** (invisible/missing sections,
  workload parity outside ±1% rendered sections, any §3.2 blocker): the
  comparison is `INVALID_BASELINE`. Report VEXOR's absolute numbers and the
  sentence "Build 42 did not render this scene correctly." **No percentage
  vs Majium, in either direction.** "VEXOR is X% faster than Majium" and
  "Majium is still faster" are both forbidden claims from a broken render.
  This is expected to be the verdict in ATM10 Lite until proven otherwise
  by a correctness-passing Build 42 run in that exact pack/profile.
- **Where Build 42 passes correctness** (plausible in small vanilla-like
  scenes): it is a legitimate parity target, compared with the §4.3 verdict
  bands. Even then, Build 42 is a whole bundle (tick, memory, culling,
  batching…), so the delta is **whole-product parity**, never "renderer vs
  renderer". S1-only VEXOR losing to whole-Majium on median frame time in a
  tick-heavy scene is expected and is not an S1 failure; S1 is judged
  against vanilla (§5.2), and parity-tracked against Build 42 for the
  roadmap (Gate M5b/M8), not gated on beating it at Stage 1.
- Build 42 is re-run in the same session, interleaved, like every baseline.
  The remembered "~45 FPS in ATM Lite" decides nothing and appears in
  reports only as history with its invalid-baseline label attached.

### 6.3 Gate order (no exceptions)

1. Identity pinned? No → `INVALID_SETTINGS_DRIFT`, stop.
2. Correctness gate on **each** config (golden scenes + workload parity:
   rendered sections within ±1%, zero missing near-field). Candidate fails
   → no perf claim, bug filed. Build 42 fails → `INVALID_BASELINE` for that
   scenario, absolute numbers only.
3. R ≥ 5 valid runs per config per workload (R = 7 target for gate
   decisions), interleaved ABBA/rotation, fresh launch per config swap,
   30–60 s warm-up excluded, 60 s measured (churn workloads: fixed scripted
   path/burst script, same seed and timing).
4. Statistics: median [Q1–Q3] of per-run medians, p95/p99, 1% low (only if
   N ≥ 1,000 frames), stutters/min, time-to-settled for churn, MSPT p95
   where an integrated server runs. Noise floor from baseline spread;
   CV > 5% → more runs or INCONCLUSIVE. Underpowered = INCONCLUSIVE,
   never "no regression".
5. Verdicts stated separately: vs vanilla (S1 pass/claim gate) and vs
   Build 42 (parity track or `INVALID_BASELINE`). Worst workload named;
   geometric-mean ratio never hides a regression.

Workloads for the S1 gate: steady terrain (V01 pose, static + slow orbit),
dense base (V02), churn burst (T02 script), teleport load (T04),
fast flight (T05), render-distance change (T06), ATM10 Lite P4 base scene
(V11 pose). Each workload runs the correctness check first, every time —
not once per build.

### 6.4 Report contents

Per regression-and-stats §9, plus S1 counters (§4) per run and the settle
evidence (queue-empty timestamp + screenshot) for every golden scene.
Invalid runs listed with codes; a config with repeated
`INVALID_CORRECTNESS` is a release blocker, not a footnote. Raw frame
arrays, screenshots, and logs retained; a number without raw data is
withdrawn.

---

## 7. Acceptance summary

S1 is accepted (Gate M5a) when **all** hold, on the low-end target:

- [ ] L1 unit suite green in CI (U01–U12)
- [ ] Golden scenes V01–V12 pass after settle, incl. ATM10 Lite P4 with
      zero invisible sections
- [ ] Transient bounds T01–T13 hold; staleness bounds §5.3 hold
- [ ] 30 min soak clean (S01)
- [ ] Steady-state parity vs vanilla; churn p95/p99/stutter not regressed;
      time-to-settled ≤ vanilla + 10%
- [ ] Counters shipped and recorded in every run
- [ ] Kill switch + fail-open verified
- [ ] Benchmark report published with vanilla comparison, and Build 42
      shown as parity verdict **only** where it rendered correctly —
      `INVALID_BASELINE` everywhere else, with no percentage claimed

Anything unchecked is `NOT_RUN` or `FAIL`, stated as such. S1 passing this
gate earns exactly one sentence: "Renderer Stage 1 is correct and does not
regress vanilla; churn gains are [measured numbers / none claimable yet]."
Stage 2 (own section store/mesher) does not start on the back of an
unproven Stage 1.
