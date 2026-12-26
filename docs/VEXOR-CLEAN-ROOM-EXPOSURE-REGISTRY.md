# VEXOR — Clean-Room Exposure Registry Process (Lane 10)

**Status:** Process definition, Phase 0. No VEXOR code exists yet; this process must be adopted before the first feature implementation.
**Companion docs:** `DEPENDENCY-AND-LICENSE-REGISTER.md` (what may be referenced), `VEXOR-ARCHITECTURE.md`, `VEXOR-ROADMAP.md`, `FEATURE-PARITY.md`.
**Policy, not legal advice.** This registry is evidence of an independent-implementation process. It does not by itself prove originality, and it does not turn copied or closely paraphrased code into clean code.

## 1. Purpose

VEXOR is an independent optimization engine. Majium stays private and separate and is never renamed, copied, or used as implementation input for VEXOR. The same rule applies to upstream optimization mods (Sodium, Lithium, EntityCulling, etc.) according to their licences in the dependency register.

The registry answers, for every feature, with evidence instead of memory:

1. Who (human or AI agent) saw what reference material, when, and at what depth?
2. Who was therefore tainted for which feature, and who was clean?
3. Who wrote the behaviour spec, who implemented from it, and who reviewed — with no person/agent holding two of those roles on the same feature where separation is required?
4. What artifacts prove the chain spec → implementation → review → test?
5. If exposure happened by accident, what was quarantined, rewritten, or dropped?

**Core rule:** exposure taints the implementer for that feature. AI agents count exactly like humans. A fresh chat window is not a clean mind if the same memory, files, summaries, or pasted context are loaded into it.

## 2. Roles

| Role | Holder | May do | Must not do |
|---|---|---|---|
| Project lead / architecture reviewer | ChatGPT | Own architecture, feature decomposition, spec approval, assignment decisions, taint rulings, release gates | Implement a feature it specced from reference material; overrule a taint record without a written ruling in the registry |
| Primary implementer | Muse (Majhail) | Implement from approved specs + vanilla/NeoForge APIs; write tests; maintain registry mechanics (files, hashes, CI checks) | Open Majium/upstream source, decompiled jars, or reference implementation detail for a feature it is implementing; accept a spec that contains code-level detail without flagging it |
| Independent reviewer | Claude | Review spec for leaked implementation detail; review diffs for similarity/structure mirroring; audit registry completeness; challenge taint rulings | Implement fixes for a feature it reviewed as clean-room auditor (it may suggest behaviour-level corrections; the implementer writes the code); approve its own spec |
| Owner / tester | Ajay | Final decisions (licence, scope, release), in-game testing, benchmark runs, approve exceptions | Be treated as a clean implementer for features where he has seen Majium/upstream internals — his tester observations enter as behaviour reports, not code direction |

Role separation per feature (hard rule):

- **Spec author ≠ implementer** whenever the spec was informed by any reference beyond public docs/behaviour.
- **Implementer ≠ clean-room reviewer** for the same feature. Claude reviews; Muse implements; ChatGPT approves architecture. If Claude ever writes implementation code for a feature, it loses reviewer status for that feature and ChatGPT must record a substitute review path or Ajay accepts the weaker evidence in writing.
- **Ajay's approval does not erase taint.** He can accept risk or re-scope a feature; he cannot declare an exposed implementer clean.

## 3. What counts as exposure

Exposure is any contact with reference material beyond what a user of the finished mod could observe. Record it at the deepest level reached.

### 3.1 Exposure levels (taint grades)

| Grade | Name | Examples | Effect |
|---|---|---|---|
| T0 | Clean | No contact with the reference for this feature; vanilla/NeoForge APIs and VEXOR's own code only | Eligible to implement |
| T1 | Behavioural | Using the mod, screenshots, FPS numbers, user-visible config/GUI, bug reports, benchmark behaviour, feature lists | Eligible to implement; record it. Behaviour is the legitimate input to a clean-room spec |
| T2 | Documentary | README/docs/wiki, changelogs, public API docs, issue discussions describing approach in prose, licence texts | Eligible only if the spec cites the doc and contains no more detail than the doc; reviewer checks. Record exact doc + version/date |
| T3 | Structural | Reading source file/class/package layout, mixin target lists, config schema internals, decompiled class/method names, architecture write-ups that mirror internal structure, Majium merged-code inventories | **Tainted for that feature.** May write specs or review; may not implement that feature |
| T4 | Code-level | Reading/copying source or decompiled code, snippets pasted into chat, translating/paraphrasing algorithms line-by-line, seeing constants/tables/formulas from the reference | **Tainted for that feature and close variants.** May not implement; any code already written from it is quarantined (Section 9) |

Notes:

- **Majium is always T3 minimum** for any feature Majium contains, because its merged code is third-party optimization code. Seeing Majium source, its jar contents, its merged-mod list at code level, or detailed internal descriptions = T3/T4 for the corresponding VEXOR feature.
- **Constants are code.** A magic number, threshold table, or formula copied from a reference is T4 even if no code text was copied. Functional constants dictated by vanilla/Minecraft itself (e.g. chunk size 16) are not taint; record the vanilla source.
- **Names are structure.** Reference class/method/field names, package layout, and config key names are T3. VEXOR names must come from VEXOR's own architecture doc or plain language.
- **AI training data** is unknowable exposure. It cannot be registered per-feature and cannot be removed. Mitigation is process, not denial: spec-first implementation, no prompting an agent to reproduce a named mod's internals, similarity review, and honest provenance wording ("implemented from spec; no reference source consulted during implementation") rather than absolute claims about model weights.

### 3.2 Exposure scope

Taint is scoped, not global. Record scope as one of:

- `feature:<id>` — one parity/feature row (e.g. `feature:entity-occlusion-culling`)
- `subsystem:<name>` — renderer, culling, tick, memory, world, batching, compat
- `project` — Majium merged source as a whole, or a full upstream codebase read broadly

When in doubt, scope wider. ChatGPT rules on scope disputes; the ruling is recorded, not argued in chat and forgotten.

### 3.3 Taint does not decay

Time, forgetting, a new session, a new model version, or summarizing the exposure does **not** cleanse T3/T4. The only remedies are reassignment to a clean implementer, re-scoping the feature so the exposed knowledge is no longer the thing being built, or dropping the feature. "I don't remember it clearly" is not a status.

## 4. AI agent identity and context taint

For AI agents, the unit of exposure is **agent + session + loaded context**, not the brand name.

Record for each agent assignment:

- Agent name and model/version if known (e.g. Muse / Muse Spark 1.3; ChatGPT model as reported; Claude model as reported). If unknown, write `UNKNOWN` — never guess.
- Session/conversation identifier or date, and whether it is a fresh session or a continuation.
- Context bundle: which files, memories, summaries, or pasted texts were loaded (list paths/titles; hash the bundle manifest where practical).
- Tools available in that session (file access, web, repo access) — an implementer session with read access to Majium paths is a standing risk even if unused; prefer sessions where reference paths are simply not present.
- Subagents spawned: each subagent inherits the parent's taint for anything in the task text or shared context. A subagent brief that contains reference detail taints the subagent. Spawned-agent results returned to the parent can taint the parent — a research lane that read reference source must return **behaviour-level findings only** to an implementer parent, or the parent becomes tainted for that feature.

Rules:

1. **Summaries carry taint.** If a summary of reference code is pasted to an implementer, the implementer is tainted at the grade the summary conveys. "Just the summary" is not a firewall unless the summary is a sanitized spec (Section 6).
2. **Memory files carry taint.** Persistent memory that describes Majium internals, merged-mod structure, or upstream implementation detail must not be loaded into an implementer session for the affected feature, or the exposure must be registered. Behaviour-level memory (feature exists, FPS observed, bug seen) is T1.
3. **One feature, one context.** Do not implement two features in one session if reference material for either was discussed in that session, unless both exposures are registered and eligibility still holds.
4. **No reference prompting.** Never prompt any agent with "how does <mod> implement X internally" as implementation input. Behaviour questions ("what does the user see when X") belong on the spec side.

## 5. The registry

### 5.1 Files

The registry lives with the VEXOR repo (not only in chat), so it survives agent/session turnover:

```text
docs/clean-room/
  EXPOSURE-REGISTRY.md        # human-readable ledger (append-only tables)
  exposure-ledger.jsonl       # machine-readable mirror, one JSON object per event
  assignments.md              # current feature assignments + eligibility
  specs/<feature-id>.md       # approved behaviour specs (the firewall artifacts)
  reviews/<feature-id>-review.md
  incidents/<date>-<slug>.md
  PROVENANCE.md               # per-feature provenance summary for release
```

Until the repo structure is created in Phase 0, these Phase 0 docs in `vexor-architecture/` are the staging copies; they move into the repo unchanged in the first commit batch. Registry entries are **append-only**: corrections are new entries referencing the old entry ID, never silent edits. Git history is part of the evidence.

### 5.2 Exposure event record

Every exposure event gets one row/object. Fields:

| Field | Meaning |
|---|---|
| `id` | `EXP-YYYYMMDD-NNN`, sequential, never reused |
| `date` | Date of exposure (or `UNKNOWN — declared <date>` for historical) |
| `actor` | Human or agent (+ model/session/context bundle ref for agents) |
| `source` | What was seen: project, version/commit if known, form (source / decompiled / docs / behaviour / chat paste / memory file) |
| `scope` | `feature:<id>` / `subsystem:<name>` / `project` |
| `grade` | T1–T4 (T0 is the absence of a record; see declarations) |
| `how` | One plain sentence: how the exposure happened |
| `declared_by` | Who recorded it (self-declaration preferred) |
| `effect` | Eligibility consequence, e.g. "tainted: may spec/review, may not implement feature:xp-merge" |

Example (illustrative format only):

```json
{"id":"EXP-20261226-001","date":"2026-12-26","actor":"Muse (Majhail), session 2026-12-26 lane work","source":"Majium merged-code inventory (historical, pre-VEXOR)","scope":"project","grade":"T3","how":"Historical Majium development before VEXOR existed; merged-mod structure known","declared_by":"Muse","effect":"Tainted for features overlapping Majium merged code at structural level; spec/review/registry roles OK; implementation requires per-feature eligibility ruling"}
```

### 5.3 Clean declarations

Absence of a record is not proof of cleanliness. Before implementation starts on a feature, the implementer files a dated declaration in `assignments.md`:

> I have not read source, decompiled code, or structural descriptions of <references> for <feature-id>. Inputs I will use: approved spec <path+hash>, vanilla/NeoForge APIs, VEXOR code. Known behavioural/documentary exposure: <EXP ids or none>.

For AI agents, the declaration also lists the session context bundle. A declaration known to be false is an incident (Section 9), not a paperwork error.

### 5.4 Seeding the registry (Phase 0, before first code)

Historical exposure must be declared honestly at adoption, at whatever grade it actually was. Known starting positions to confirm and record — each actor declares their own; nobody declares for another:

- **Ajay:** owner of Majium, has seen its behaviour and directed its development. Declare actual depth per subsystem. Tester role unaffected.
- **Muse (Majhail):** primary builder of Majium merged code historically → expect T3/T4 project-scope exposure for overlapping features. This is the central staffing problem of VEXOR and must be faced in assignments (Section 7), not papered over.
- **ChatGPT:** declares its own Majium/upstream exposure from architecture work.
- **Claude:** declares its own; reviewer independence depends on it.

Undeclared = `UNKNOWN`, and `UNKNOWN` is treated as tainted for implementation until declared. Nobody is assigned implementation on an `UNKNOWN`.

## 6. The spec firewall

The spec is the only bridge from reference knowledge to implementation. A spec that leaks implementation detail taints its reader.

### 6.1 Spec contents (allowed)

- User-visible behaviour: what happens, when, with what settings, in plain words.
- Inputs/outputs, invariants, conservation rules (e.g. "total XP value is conserved exactly"), edge cases, failure behaviour (fail-open to vanilla).
- Acceptance criteria and test scenes, performance targets as numbers to meet/beat (targets are behaviour, not implementation).
- Vanilla/NeoForge API surface to use (public APIs are fair input for everyone).
- Constraints from VEXOR's own architecture doc (module boundaries, budgets, threading rules).

### 6.2 Spec contents (forbidden)

- Reference class/method/field/package names, file layout, mixin target lists copied from a reference.
- Algorithms described at code level ("iterate X, cache Y in a map keyed by Z, evict when…") where that description mirrors the reference rather than stating a behavioural requirement. State the requirement ("repeated lookups within a tick must not re-scan"), let the implementer choose the mechanism.
- Constants, thresholds, tables, or formulas from the reference, unless dictated by vanilla or independently derived and the derivation is shown in the spec.
- Code snippets, pseudocode that tracks reference code, config key names copied from a reference, GUI layout copied from a reference.
- "Do it like <mod>" in any form.

### 6.3 Spec workflow

1. Spec author (may be tainted — that is the point of the firewall) drafts `specs/<feature-id>.md`, citing behavioural/documentary sources by EXP id.
2. Claude reviews the spec **only for leakage** (forbidden contents above) before the implementer sees it. Leakage found → spec revised; if the implementer already read the leaky version, register exposure at the leaked grade and re-check eligibility.
3. ChatGPT approves the sanitized spec (architecture fit + acceptance criteria). Record spec hash at approval; implementation is against that hash. Spec changes after implementation starts get a new hash and a note; behaviour changes are fine, newly leaked detail is an incident.
4. Implementer works from the approved spec + APIs only. Questions go back through ChatGPT/Claude as behaviour questions; answers are appended to the spec, not given as private implementation hints.

## 7. Assignment workflow

No feature implementation starts without an assignment record. Steps:

1. **Feature defined:** id, parity row or new-feature note, subsystem, acceptance criteria draft.
2. **Exposure check:** look up registry for every candidate actor at feature/subsystem/project scope. `UNKNOWN` = tainted until declared.
3. **Roles assigned:** spec author, implementer, reviewer, approver — respecting Section 2 separation and grade eligibility:
   - T0/T1 → may implement.
   - T2 → may implement only with cited docs + reviewer leakage check.
   - T3/T4 → spec, review, architecture, testing, registry, benchmark, docs. Not implementation of that scope.
4. **The Majium-overlap problem, stated plainly:** if Muse is T3/T4 for a feature because of Majium history and Muse is also the primary implementer, the honest options are: (a) assign implementation to a clean agent/session with a context bundle free of Majium internals and a sanitized spec, with Muse reviewing behaviour/tests only; (b) re-scope the feature so the implementation problem is genuinely different (different mechanism required by VEXOR architecture, decided by ChatGPT and recorded); or (c) Ajay accepts weaker clean-room evidence for that feature in writing, with provenance wording adjusted to match reality. Pretending the exposure did not happen is not an option. Which option applies is decided per feature by ChatGPT + Ajay before work starts, and recorded.
5. **Context bundle frozen:** implementer session's loaded files/memory listed in the assignment. Reference paths excluded where the tooling allows.
6. **Declaration filed** (Section 5.3) by the implementer.
7. **Spec approved + hashed** (Section 6.3) before code.
8. **Implementation** in a branch named with the feature id. Commits reference spec hash. No reference material opened mid-feature; needing to check "how the original behaves" = stop, ask a behaviour question through the firewall, log it.
9. **Review:** Claude reviews diff for (i) spec conformance, (ii) structural/name/constant similarity to any reference it knows, (iii) registry completeness. ChatGPT reviews architecture fit. Findings recorded in `reviews/<feature-id>-review.md`, including "no similarity concerns found" when true — silence is not a review.
10. **Test + benchmark:** Ajay tests in game against acceptance criteria; benchmark per roadmap gates. Test evidence linked (Section 8).
11. **Provenance entry** written (Section 8.2) and assignment closed. Feature is not "done" for release until provenance exists.

Assignment record fields: feature id, dates, actors+roles, EXP ids consulted, eligibility ruling (incl. Section 7.4 option if used), context bundle, spec path+hash, branch, review path, test evidence links, provenance entry id, status (`proposed / speccing / implementing / in-review / accepted / quarantined / dropped`).

## 8. Evidence artifacts

### 8.1 Per-feature evidence pack

```text
docs/clean-room/specs/<feature-id>.md            (approved, hashed)
docs/clean-room/reviews/<feature-id>-review.md   (Claude + ChatGPT findings)
docs/clean-room/assignments.md                   (assignment + declaration rows)
docs/clean-room/EXPOSURE-REGISTRY.md             (EXP rows relied on)
docs/clean-room/exposure-ledger.jsonl            (mirror)
PROVENANCE.md entry                              (summary, below)
```

Plus normal engineering evidence: branch/commits, CI verifyJar output (one mod entry, no nested jars, no upstream packages, mixin↔class match, SHA-256), test results, benchmark records. Clean-room evidence and correctness evidence are separate; both required.

### 8.2 PROVENANCE.md entry (per feature/dependency/asset)

- Feature id and plain-language description.
- Spec author, implementer, reviewer, approver (agents with model/session refs).
- References consulted on the spec side: project, version, licence, date, EXP ids.
- Implementer exposure status: grades + declaration date; Section 7.4 option if used, in plain words.
- Third-party code included: expected **none**. Any exception names the code, licence, and where the licence text is kept — and requires Ajay's prior approval per the dependency register.
- Asset origin (textures/GUI/lang): who made it, from what.
- Tests/benchmarks run, jar SHA tested by Ajay.

### 8.3 Integrity rules

- Ledger is append-only; `exposure-ledger.jsonl` and the markdown table must match — CI or a pre-release check diffs ids/grades between them.
- Spec hashes recorded at approval; a spec edited after implementation without a new hash entry fails audit.
- Registry files are committed, not kept only in chat or agent memory. Chat declarations are transcribed into the registry the same day, with the chat date noted.
- No entry, no merge: a feature branch without assignment + declaration + spec + review does not merge, however good the code is.

## 9. Incidents: accidental exposure or suspected copying

Triggers: implementer opens reference source mid-feature; a spec is found to contain leaked detail after implementation; a reviewer spots structural/constant similarity; a paste in chat contains reference code; a subagent returns implementation detail to an implementer parent; a declaration turns out false.

Response, in order:

1. **Stop** work on the feature. Do not delete anything — evidence first.
2. **Register** the exposure (EXP entry, honest grade/scope) and open `incidents/<date>-<slug>.md`: what happened, who/what is affected, which commits/files.
3. **Quarantine:** mark branch/commits quarantined in `assignments.md`; quarantined code does not merge and is not used as a reference for the rewrite (reading it to "rewrite differently" re-taints).
4. **Rule:** ChatGPT + Claude assess; Ajay decides. Outcomes: reassign to clean implementer with sanitized spec; re-scope; drop feature; or (only where exposure was genuinely T1/T2) continue with recorded reasoning.
5. **Rewrite** from spec by an eligible implementer if the feature continues. Similarity review of the rewrite is mandatory.
6. **Record outcome** in the incident file and provenance. Incidents are normal process events, not shame events — hiding one is the violation.

## 10. Audit

### 10.1 When

- **Pre-assignment:** eligibility check (Section 7.2) — every feature, no exceptions.
- **Pre-merge:** assignment complete, declaration present, spec hash matches, review recorded, provenance drafted.
- **Pre-release:** full registry audit (below) before any public alpha/beta or CurseForge/Modrinth upload.
- **On incident:** scoped audit of affected feature + anything sharing its spec/session.
- **Periodic:** at each roadmap phase gate, Claude audits registry vs git history (commits without assignments, specs without hashes, ledger/markdown mismatch).

### 10.2 Pre-release audit checklist

- [ ] Every shipped feature has assignment + declaration + approved spec (hash) + review + provenance entry.
- [ ] Every actor's historical exposure declared; no `UNKNOWN` implementers.
- [ ] Ledger JSONL ↔ markdown registry consistent; no reused EXP ids; corrections are append-only.
- [ ] No quarantined code in the release branch history; verifyJar passes (no upstream packages, no nested jars, one mod entry).
- [ ] Dependency register current: every dependency/reference licence verified at pinned version; unknown = all-rights-reserved treated as such.
- [ ] CREDITS.md wording true ("inspired by the idea of X; implementation original" only where the evidence supports it); no implied endorsement.
- [ ] Section 7.4 exceptions listed in provenance in plain words; marketing/README claims match evidence strength.
- [ ] Incidents all closed with recorded outcomes, or release blocked on open ones.
- [ ] Jar SHA-256 in provenance = jar Ajay actually tested.

### 10.3 Similarity checks and their limits

Reviewers may compare VEXOR code against references **on the review side only** — that comparison itself is T3/T4 exposure for the reviewer, which is fine because the reviewer does not implement that feature. Automated similarity/token scans may be used as a tripwire, with limits recorded: similarity tools flag idiomatic code (everyone writes the same loop) and miss paraphrase. A clean scan is supporting evidence, never proof; a flagged scan triggers human review, not automatic guilt. Scan tool, version, date, and result go in the review file. Reference code used for scanning is never committed to the VEXOR repo and never shown to the implementer.

## 11. Worked example (illustrative)

Feature `feature:xp-orb-merge` (parity row; Majium contains XP merge behaviour).

1. Registry check: Muse T3 project-scope (Majium history) → cannot be sole clean implementer under strict reading. ChatGPT + Ajay pick Section 7.4 option (a): clean implementer session, context bundle = architecture doc + spec only, no Majium memory loaded; Muse writes acceptance tests from spec and reviews behaviour, Claude reviews diff.
2. Spec author (ChatGPT, tainted side OK) writes behaviour spec: orbs merge when close, total XP conserved exactly, merge radius/cooldown as VEXOR-chosen values with derivation from gameplay feel, not copied constants; config toggle plain name; fail-open = vanilla orb behaviour.
3. Claude leakage-checks spec: no reference names/constants/algorithm detail → approved, hash recorded.
4. Implementer declaration filed with context bundle list. Implementation branch `feature/xp-orb-merge`, commits cite spec hash.
5. Claude similarity review: structure/names/constants compared review-side; result recorded. ChatGPT architecture check. Ajay in-game test: conservation verified, no lost/duplicated XP.
6. Provenance entry written; assignment closed. If step 1 had instead chosen option (c), provenance would say so plainly.

## 12. Adoption checklist (Phase 0)

- [ ] ChatGPT, Muse, Claude, Ajay each file historical exposure declarations; registry seeded (Section 5.4).
- [ ] `docs/clean-room/` structure created in VEXOR repo first commit batch with this process, dependency register, CREDITS/PROVENANCE shells.
- [ ] Assignment template + declaration template committed.
- [ ] CI/pre-merge check: feature branch requires assignment id in PR/commit; ledger↔markdown consistency check.
- [ ] First feature assignment run through Sections 6–7 end-to-end before any feature code is written.
- [ ] Ajay confirms: Majium paths/repo never opened from VEXOR implementer sessions; VEXOR history never contains Majium code.

## 13. One-page summary

Declare exposure honestly, grade it T1–T4, scope it, never let it decay on paper. Tainted actors write specs and review; clean actors implement from sanitized, hashed specs; Claude checks specs for leakage and diffs for similarity; ChatGPT rules on eligibility; Ajay decides and tests but cannot un-taint anyone. AI sessions and their loaded context are the unit of exposure — summaries and memory carry taint. Every feature leaves an evidence pack; no entry, no merge. Accidents stop, register, quarantine, rewrite. Audit at merge, phase gates, and release. Where strict separation is impossible because of Majium history, say so in provenance and choose a recorded option — never pretend.
