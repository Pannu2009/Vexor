# Vexor — third-party notices

Vexor is a converted merged build for Minecraft 1.21.1 (NeoForge). It contains code
from the projects below, each under its own license. Available license texts and notices ship under `licenses/`. Redistribution must comply with each component license and all applicable notices.

## Components

- **ChronicX / ChronicExtra** — original Vexor code by Arzh. Licence:
  All Rights Reserved (`licenses/chronicx/LICENSE.md`).
  Includes third-party code noticed in `licenses/other-components/THIRD-PARTY-NOTICE.txt`:
  Fabric API libraries (Copyright (c) 2016 FabricMC, Apache-2.0),
  lodborg's interval tree library (Copyright (c) 2016 lodborg, MIT),
  coderbot's mip-map generator patches (Copyright (c) 2021 Coderbot, MPL-2.0);
  texts in `licenses/other-components/`.
- **MemoryFix** — original Vexor code by Arzh. No third-party license.
- **DynamicFix** — original Vexor code by Arzh. No third-party license.
- **SwiftDraw** — original Vexor code by Arzh. No third-party license.
- **TerrainForge** — original Vexor code by Arzh. No third-party license.
- **OrbMerge** — original Vexor code by Arzh. No third-party license.
- **TickTrim** — original Vexor code by Arzh. No third-party license.
- **CullForge** — original Vexor code by Arzh. No third-party license.
- **Flywheel** 1.0.7 and **Vanillin** 1.1.4 — Jozufozu, PepperCode1.
  Copyright (c) 2021-2024 Jozufozu.
  License: MIT (license text not separately present in this archive).
- **TrimKit** — original Vexor code by Arzh. No third-party license.
  (Entity occlusion / mob draw distance outside TrimKit remain original
  project code; no EntityCulling, BadOptimizations,
  Chloride, Saturn or Ksyxis code is included.)

- **QuickCraft** — original Vexor code by Arzh. No third-party license.
- **MindTrim** — original Vexor code by Arzh. No third-party license.
- **LeakSeal** — original Vexor code by Arzh. No third-party license.
- **LightForge** — original Vexor code by Arzh. No third-party license.
  RxJava 3.1.8 shaded in for TaskFlow (Apache-2.0, ReactiveX).
- **TaskFlow** — original Vexor code by Arzh. No third-party license.

## Bundled libraries (add license texts if shipped in jar)

- Forgified Fabric API modules (jar-in-jar, under `assets/ffapi/`).

## Notes

- No component is relicensed by inclusion in Vexor. GPL/LGPL components remain under
  GPL/LGPL.
- Original copyright notices in source files are retained.
- Minecraft is a trademark of Mojang/Microsoft; this is an unofficial personal build.


## License-file audit note

The supplied build-46 archive did not contain separate full license texts for every component named above. Missing texts have not been fabricated. Verify and add the applicable upstream license files before redistribution. Existing source-file copyright and attribution notices are retained.

## Chronic suite (own code)
ChronicBrain, ChronicCore, ChronicCompact, ChronicCache, ChronicStore, ChronicDisk, ChronicLoad, ChronicStream: All Rights Reserved, Ajay Pannu (Arzh), own code only. Per-module licence files under licenses/<module>/LICENSE.md.
