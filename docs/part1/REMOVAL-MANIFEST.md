# Removal manifest (apply to shipped tree; verified on a copy)

No patch file is shipped, deliberately: a deletion patch would redistribute
the upstream code being removed. This manifest + removed-files.txt is the
complete, reproducible instruction set.

## Delete directories (59 Java files, 8,573 lines — full list in removed-files.txt)
- `common/src/main/java/com/arzh/majium/scalablelux/` (33 files, 5,892 lines)
- `common/src/main/java/com/arzh/majium/flowsched/` (26 files, 2,681 lines)

## Delete files
- `common/src/main/resources/majium-light.mixins.json`
- `licenses-shahid/scalablelux-LGPL-3.0.txt` — only together with the code deletion above
- `licenses-shahid/flowsched-MIT.txt` — only together with the code deletion above

## Edit files
- `build.gradle`: remove the RxJava `ffapiEmbed` dependency line (line 35).
- `neoforge/src/mod/resources/META-INF/neoforge.mods.toml`: remove the
  `[[dependencies.majium]] modId = "scalablelux" type = "incompatible"` block
  (owner decision: keeping it only blocks the standalone mod; see spec).
- `neoforge/.../MajiumForgeMod.java`: remove the config-migration pair
  `{"majium-scalablelux.properties", "majium-light.properties"}`.
- `NOTICE-shahid.md`: remove the ScalableLux/FlowSched/RxJava entry —
  only in the same change that deletes the code.

## Keep (do not touch)
- Access-transformer light-engine entries (standard MC terms; used by live code).
- All other licences/notices.

## Post-removal verification (must all pass)
```
grep -rniE 'scalablelux|flowsched|rxjava|reactivex|majium-light' <tree>   # expect zero
grep -rnE 'import com\.arzh\.majium\.(scalablelux|flowsched)' --include='*.java' <tree>  # expect zero
```
Verified on a copy 2026-12-26: both zero. Then compile + boot-test on a
machine with Minecraft/NeoForge dependencies (NOT_RUN here).
