# VEXOR M5-M7 Status (audit-corrected rc2; Agent-2 P1 pass 0.4.2-rc3)
M5 compat: CompatLogic is single source of truth. HARD ids declared
incompatible in neoforge.mods.toml (sodium, embeddium, rubidium,
optifine, iris, oculus, euphoria_patcher, reeses_sodium_options,
sodium_extra, chloride, saturn); FEATURE_OVERLAP ids (entityculling,
clumps, badoptimizations) gate overlapping VEXOR modules at boot
instead of blocking loading. displayTest ignore, client/common
separation. Modpack matrix NOT_RUN.
M6 stability: WeakReference level, bounded caches, per-field config
persist with honest failure + retry queue + slider debounce, fail-soft
mixins with cost-once diagnostics, safe-mode registry + adaptive gate
accuracy. Long-duration NOT_RUN.
M7 performance: particle cap, culling budgets (rotating priority per
8ms window + voxel-probe cap), XP merge (cursor scan, 8192 iterated/pass
max), small skips, adaptive presets (Balanced = recommendation).
No FPS claim, M1 baselines BLOCKED.
Runtime NOT_RUN. M8 RC not approved; stop before M9.
