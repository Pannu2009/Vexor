# VEXOR — License Comparison (Phase 0 correction, NO decision)

General information, not legal advice. Ajay owner decides; nothing published on his behalf. Until pick: public repo with no license = all-rights-reserved by default. VEXOR own license never authorizes copying LGPL/GPL/PolyForm/ARR reference code; clean-room applies regardless. Minecraft EULA/NeoForge/platform rules separate; mods must not be sold per Mojang EULA regardless license.

| Issue | MIT | Apache-2.0 | LGPL-3.0-only/or-later | All Rights Reserved |
|---|---|---|---|---|
|Fork/publish fork|Yes, closed allowed|Yes, closed allowed|Yes, modified VEXOR must stay LGPL/GPL, source+notices|No without permission|
|Modpack bundle jar|Yes with notices|Yes license+notices+mark changes|Yes notices+source available|No; manifest reference to official file different|
|Mirror/re-upload|Yes with notices|Yes with conditions|Yes if compliant, cannot stop competitor mirror|No, takedown basis|
|Closed addon via API|Yes|Yes|Generally yes separate mod, VEXOR part replaceable|Only with stated API permission|
|Source duty per jar|No|No|Corresponding source exact version|No|
|Patent|Silent, uncertainty|Express grant + retaliation termination|Express via GPL-3.0|None unless written|
|Trademark/name|Silent|Expressly no grant|No trademark grant|Copyright control, trademark separate|
|Contributions|Silent, need CONTRIBUTING/DCO|Inbound=outbound Apache default|Normally same LGPL, proprietary relicense hard|Messy without CLA/terms|
|Notice burden|Low|Higher, NOTICE carry|High, COPYING+COPYING.LESSER, change marks|State allowed uses explicitly|
|Later change|Old grants irrevocable; contributor code limits|Same|Old LGPL grants remain; outside contributions block proprietary|To open later easier if sole copyright|
|Revenue/control|Forks/mirrors may divert|Same|Same|Official pages only authorized, strongest control|
|CurseForge/Modrinth|Hostable|Hostable|Hostable, SPDX LGPL-3.0-or-later etc|Hostable; distribution toggle ≠ license|

Upstream mixing: MIT/BSD/Apache components compatible with notices under any choice (Apache conditions travel). MPL files stay MPL. LGPL upstream needs separate/replaceable component + source/notices, cannot relabel ARR. GPL upstream forces GPL combined work, kills MIT/Apache/LGPL-only/ARR combined distribution. ARR/protective/PolyForm upstream: no cure by VEXOR license, permission/exclude/clean equivalent only. External dependency easier than bundled/shaded.

Questions for Ajay+ChatGPT: closed forks acceptable? mirrors/modpack bundling? outside contributions + CLA/DCO? patent/trademark importance? API addons? name/logo/assets separate license? future proprietary edition? control vs adoption/revenue? Specify LGPL variant if chosen. Record pick, add LICENSE + jar license field + platform fields matching, only after decision.
