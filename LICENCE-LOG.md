# LICENCE LOG

Rule: a part's upstream credit/licence comes off only after that part is
fully replaced in the shipped tree and verified. Until then it stays.
Similarity percentages are not legal clearance; no licence-clear claim
is made anywhere in this tree. Personal/local first, no public release.
Reconciled 2026-12-26 final integration: every part 1–10 and every
feature area has exactly one row below.

| Part / area | Upstream licence | Status | Credit kept / removed + justification |
|---|---|---|---|
| Part 1 — ScalableLux | LGPL-3.0-only | dead in Majium (mixins unregistered, entrypoint zero callers — proof in docs/part1/); removal verified on a copy, pending application to shipped tree | **Kept** — notice + licence text come off only in the same change that deletes the code from the shipped tree and post-removal grep passes |
| Part 1 — FlowSched | MIT | dead with ScalableLux; removal verified on copy, pending application | **Kept** — MIT notice required while code remains; removed only with the code deletion |
| Part 1 — RxJava (FlowSched dependency) | Apache-2.0 | shaded dependency, orphaned once FlowSched is deleted | **Kept** while the dependency ships; removed together with FlowSched deletion |
| Part 2 — Noisium | LGPL | replaced-in-this-tree (com.arzh.vexor.world; no Minecraft adapter yet), not yet shipped in Majium | **Kept** — removal only after shipped + verified |
| Part 3 — Immersive Optimization | GPL | replaced-in-this-tree (com.arzh.vexor.tick; no Minecraft adapter yet), not yet shipped | **Kept** — removal only after shipped + verified |
| Part 4 — ImmediatelyFast | LGPL | replaced-in-this-tree (textbatch; MC adapter compile-unverified, no wiring), not yet shipped | **Kept** — removal only after shipped + verified |
| Part 5 — MoreCulling | GPL | replaced-in-this-tree (com.arzh.vexor.culling; no Minecraft adapter yet), not yet shipped | **Kept** — removal only after shipped + verified |
| Part 6 — ModernFix | LGPL | replaced-in-this-tree (com.arzh.vexor.memory + startup; no MC adapters yet), not yet shipped | **Kept** — removal only after shipped + verified |
| Part 7 — Lithium | LGPL | replaced-in-this-tree (com.arzh.vexor.logic; no Minecraft adapter yet), not yet shipped | **Kept** — removal only after shipped + verified |
| Part 8 — Sodium renderer/settings | PolyForm Shield 1.0.0 | replaced-in-this-tree (original renderer + host wiring; mesher/portal producer/platform still missing), not yet shipped | **Kept** — removal only after shipped + verified |
| Part 9 — FerriteCore | MIT | replaced-in-this-tree (own code; no upstream code in this tree), still present in Majium | **Kept in Majium** — MIT notice required while present there |
| Part 9 — Clumps | MIT | replaced-in-this-tree (own code), still present in Majium | **Kept in Majium** — MIT notice required while present there |
| Part 9 — FastSuite | MIT | replaced-in-this-tree (own code), still present in Majium | **Kept in Majium** — MIT notice required while present there |
| Part 9 — AI Improvements | MIT | replaced-in-this-tree (own code, opt-in default-off), still present in Majium | **Kept in Majium** — MIT notice required while present there |
| Part 9 — AllTheLeaks | MIT | replaced-in-this-tree (own code), still present in Majium | **Kept in Majium** — MIT notice required while present there |
| Part 10 — EntityCulling behaviour | claimed own in Majium | own pure-logic core in this tree (culling arbiter), not yet shipped/wired | **Kept** — any upstream credit in Majium stays until shipped + verified |
| Part 10 — BadOptimizations behaviour | claimed own in Majium | own pure-logic cores in this tree (extras policies), not yet shipped/wired | **Kept** — as above |
| Part 10 — Sodium Extra behaviour | claimed own in Majium | own extra-settings core in this tree, not yet shipped/wired | **Kept** — as above |
| Part 10 — Chloride behaviour | claimed own in Majium | own pure-logic cores in this tree, not yet shipped/wired | **Kept** — as above |
| Part 10 — Ksyxis behaviour | claimed own in Majium | own spawn-chunk policy in this tree, not yet shipped/wired | **Kept** — as above |
| Saturn | — | skipped by instruction | n/a — nothing implemented, nothing removed |
| Fabric API bits | Apache-2.0 | present where headers exist in Majium | **Kept** — headers never stripped |

VEXOR original code in this tree contains no upstream code, names, or
assets; that statement is provenance, not a licence-clearance claim.
