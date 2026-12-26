# M8 Owner Test Checklist (exact CI jar SHA from verify-jar.txt)
- [ ] Menu launch, Mods list VEXOR 0.4.2-rc3; verify-jar.txt commit == CI head SHA
- [ ] Log shows module summary + mixin observed summary; /vexor diagnostics in world
- [ ] Mods -> VEXOR -> Config opens, tabs/search/toggles/sliders, restart persistence (per-field)
- [ ] Adaptive tab: Analyse, stage Fastest/Balanced/Best Video diff (Balanced = recommendation values), Confirm, Undo; restart, undo still offered
- [ ] Adaptive exactness: stage, change a setting manually, Confirm must refuse; stage, wait >120s, Confirm must refuse (expired); undo after manual change leaves that field alone
- [ ] Safe mode ON: Adaptive tab + /vexor adaptive confirm/undo change and save nothing; diagnostics shows adaptive DISABLED
- [ ] Config save honesty: XP fields from title screen / joined dedicated server — status must not claim saved when write fails; restart persistence check
- [ ] /vexor adaptive analyse|fastest|confirm|undo
- [ ] New world, terrain/chunks, 10 min stability
- [ ] Save/reload, remove VEXOR reload, re-add
- [ ] Entity behind wall, distance culling, paintings backs; players/named/glowing/bosses/projectiles/ridden always draw
- [ ] XP merge total preserved (incl. stacked-count orbs), Mending, no merge through wall
- [ ] Particle cap, toast hide, rain/snow toggle, tutorial/FOV
- [ ] Safe mode early config: all non-core modules report DISABLED (safe mode) incl. particle-cap
- [ ] EntityCulling/Clumps/BadOptimizations present: loads, overlapping VEXOR feature gated + logged
- [ ] Dedicated server boot, join vanilla server
- [ ] Sodium/Iris present = clear incompatible message (no provides claim)
- [ ] ATM10 Lite correctness (no invisible chunks claim until seen)
Runtime NOT_RUN until owner checks. M8 NOT approved; M9 forbidden.
