# M8 Owner Test Checklist (exact CI jar SHA from verify-jar.txt)
- [ ] Menu launch, Mods list VEXOR 0.4.1-rc2
- [ ] Log shows module summary + mixin observed summary; /vexor diagnostics in world
- [ ] Mods -> VEXOR -> Config opens, tabs/search/toggles/sliders, restart persistence (per-field)
- [ ] Adaptive tab: Analyse, stage Fastest/Balanced/Best Video diff, Confirm, Undo; restart, undo still offered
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
