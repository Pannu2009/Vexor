# VEXOR Parity Matrix — M4 (30-agent swarm)
Status honest: IMPLEMENTED_UNTESTED = code in jar, runtime NOT_RUN. No FPS claims (M1 baselines BLOCKED).
| Area | VEXOR M4 | Status |
|---|---|---|
| Entity occlusion/distance/BE distance/backs | M2M3 wired | IMPLEMENTED_UNTESTED (0.1.1 tested by Ajay, scope limited) |
| XP merge | wired, count fix | IMPLEMENTED_UNTESTED |
| Toast/rain/tutorial/FOV/empty particle | wired | IMPLEMENTED_UNTESTED |
| Particle cap | NEW wired config particle_cap_per_50ms default 0=off | IMPLEMENTED_UNTESTED |
| Recipe cache | pure logic + tests, adapter NOT wired | PARTIAL |
| Memory dedup/leak guard/startup lazy | pure logic, leak fix WeakReference level | PARTIAL |
| Fog/animation/batching | pure logic, adapter NOT wired | PARTIAL |
| Tick skip/AI cache | pure logic default off, adapter NOT wired | PARTIAL |
| Spawn chunk/worldgen/light queue | pure logic default off, adapter NOT wired | PARTIAL |
| Adaptive scoring/presets | pure logic own scale, UI not built (Claude UI rejected) | PARTIAL |
| Compat logic | pure logic, loader declarations not added | PARTIAL |
| Renderer replacement | not started Stage1 plan only | MISSING |
| Light engine replacement | excluded v1 | EXCLUDED |
| Sign text/debug skip | NOT_DONE | MISSING |
