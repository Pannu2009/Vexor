# VEXOR — Dependency & License Register

Policy, not legal advice. Verify LICENSE at exact version/commit before each feature; unknown = all-rights-reserved. Credit is courtesy, never permission. No entry, no merge.

## Clean-room process
Spec role (may read references, writes behaviour spec only, no code/names/structure) ≠ implementation role (spec + vanilla/NeoForge APIs only, never opens reference/Majium source for that feature). Exposure taints implementer for that feature — AI agents count same. Majium merged source goes only to spec/review side, never implementers. PROVENANCE.md entry per feature/dependency/asset: spec author, implementer, references+version+license+date, no-exposure confirmation, third-party code included (expected: none), asset origin, tests.

## Dependencies
| Dependency | Use | License/status | Rule |
|---|---|---|---|
|Minecraft 1.21.1|game APIs|Mojang EULA|APIs only, no assets copied|
|NeoForge 21.1.x|loader/events|LGPL-2.1 (verify pin)|Normal dependency, no shading|
|Java 21|runtime|GPL+CE|Toolchain|
|Mixin (via NeoForge)|injection|MIT (verify)|Provided, not shaded|
|JUnit 5 / GameTest|tests|EPL-2.0 / NeoForge|Test only|
|VEXOR own license|—|All Rights Reserved (owner-selected)|ARR; nobody changes LICENSE without Ajay|
No other runtime dependency approved. Any addition: license read+recorded+Ajay approval case-by-case.

## Reference categories (behaviour/docs only unless stated)
| Category | Projects | Rule |
|---|---|---|
|MIT|FerriteCore, Clumps, FastSuite, AllTheLeaks, Ksyxis|Adaptable with notice, prefer rebuild; reuse only small/generic+ledger+license text kept|
|LGPL-3.0|Lithium, ModernFix, ImmediatelyFast, Noisium, ScalableLux, Sodium Extra, Saturn|No copying in; clean-room behaviour|
|GPL-3.0|MoreCulling, Immersive Optimization|Own equivalent only; MoreCulling author asks no merging without permission|
|PolyForm Shield|Sodium current|Non-compete: competing renderer from its code banned; implementers never read current source|
|Protective/ARR/unresolved|EntityCulling, Chloride (bundling forbidden), AI Improvements (conflict→ARR), BadOptimizations (ISC vs MIT conflict→verify)|Behaviour/docs only or skip|

## Red lines
Copy/translate/close-paraphrase code/comments/config/lang/assets; shade/bundle/jar-in-jar another mod; remove license/author names; Majium source as implementation input; implementer peeking mid-feature; VEXOR history containing Majium code; unrecorded dependency. Stop and ask Ajay.
CREDITS.md: "Inspired by idea of X; VEXOR implementation original" only when true; no endorsement/partnership implied; other names only factual compat mentions.

## Reference exposure (2026-12-25)
Owner-provided Majium Build 42 zip: filename inventory only by the audit-correction implementer (no source/assets/lang/shader content read or copied, nothing extracted into this tree, zip never published). Used to verify 18 parity-row behaviour descriptions + backlog targets. Per-feature exposure table in PROVENANCE.md. Upstream obligations noted there (GPL/LGPL/MIT components inside Majium); VEXOR ships none of that code. No clean-room claim beyond that recorded evidence.
