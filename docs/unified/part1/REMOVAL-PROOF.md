# Removal proof — reproducible greps with actual outputs

Repo inspected: `majium-optimised-personal` (copy; original untouched).
All commands run 2026-12-26 from repo root.

## 1. Mixin config exists but is not registered

`common/src/main/resources/majium-light.mixins.json` exists, package
`com.arzh.majium.scalablelux.mixin`, listing 12 common + 2 client mixins.

```
$ grep -oE 'config = "[^"]+"' neoforge/src/mod/resources/META-INF/neoforge.mods.toml | sort > registered.txt   # 31 configs
$ find . -name '*.mixins.json' -o -name '*.mixin.json' | xargs -n1 basename | sort > ondisk.txt                 # 26 configs
$ comm -13 registered.txt ondisk.txt
majium-light.mixins.json
```

It is the **only** on-disk mixin config not registered in mods.toml.
No other file references it: `grep -rn 'majium-light' .` returns only the
config-migration pair in MajiumForgeMod.java and dead-package internals.
Reconciliation: the file is a leftover; NeoForge only applies [[mixins]]
configs listed in mods.toml, so these 14 mixins never apply.

## 2. mods.toml `scalablelux` entry reconciled

Not a [[mods]] entry and not in `provides` (provides = sodium, indium only).
It is a `[[dependencies.majium]]` block: `modId = "scalablelux"`,
`type = "incompatible"`. Metadata only; loads no code.

## 3. Entrypoint zero callers

```
$ grep -rn 'ScalableLuxEntrypoint' .
./common/src/main/java/com/arzh/majium/scalablelux/common/ScalableLuxEntrypoint.java:5:public class ScalableLuxEntrypoint {
```
One hit: its own declaration. Its `init()` is never called.

## 4. No references from outside the two packages

```
$ grep -rnE 'import com\.arzh\.majium\.(scalablelux|flowsched)' --include='*.java' . | grep -vE '/majium/(scalablelux|flowsched)/'
(no output)
$ grep -rnE 'com\.arzh\.majium\.(scalablelux|flowsched)' . | grep -vE '/majium/(scalablelux|flowsched)/|majium-light.mixins.json'
(no output)
```
FlowSched usage: 5 imports, all from inside the lighting package; reverse
direction 0. The only outside textual mentions are: NOTICE entry, the
mods.toml incompatible entry, and the config-migration filename pair in
MajiumForgeMod.java (line 77).

## 5. RxJava only inside FlowSched

`grep -rniE 'rxjava|io\.reactivex' .` → NOTICE line, one build.gradle
dependency (`ffapiEmbed 'io.reactivex.rxjava3:rxjava:3.1.8'`, line 35), and
imports in 5 FlowSched files. Nothing else uses it; removing FlowSched
orphans the dependency, so the manifest removes it too.

## 6. Inventory

| Package | Java files | Lines |
|---|---|---|
| scalablelux | 33 | 5,892 |
| flowsched | 26 | 2,681 |
| **Total** | **59** | **8,573** |

Plus: 1 mixin config JSON, 2 licence texts, 1 build dependency line,
1 mods.toml block, 1 config-migration pair, 1 NOTICE entry.
Config/lang/assets: no lang keys or assets reference either name
(resources grep hits only the mixin JSON and mods.toml).

## 7. Applied to a copy — post-removal proof

Manifest applied to a full copy at /tmp (original untouched):

```
$ grep -rniE 'scalablelux|flowsched|rxjava|reactivex|majium-light' . 
ZERO REFERENCES
$ grep -rnE 'import com\.arzh\.majium\.(scalablelux|flowsched)' --include='*.java' .
ZERO IMPORTS
```

## Compile status

Full Majium compile NOT attempted (Minecraft/NeoForge dependencies not
resolved in this environment). Removal safety rests on the zero-reference
proof above: no remaining file names the removed packages, so no remaining
compilation unit can depend on them. Runtime: NOT_RUN.
