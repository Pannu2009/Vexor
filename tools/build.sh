#!/usr/bin/env bash
# Lane 16 -- reproducible LOCAL build route for vexor-wired.
#
# Local only: no downloads, no Gradle, no push, no CI. Every input must
# already exist on this machine; the script fails fast and names the
# missing file instead of fetching anything.
#
# Route (same shape as the vexor-0.0.1-renderer-test.jar build):
#   javac (JDK 21) over src/main/java + src/platform/java against the
#   NeoForge 21.1.268 patched jar + 7 cached modules-2 libraries,
#   then package classes + src/main/resources + LICENSE/NOTICE into
#   vexor-0.0.2-wired-test.jar with the mods.toml version stamped at
#   packaging time (src/ is never edited by this script).
#
# Usage:
#   lanes/lane16/build.sh                 compile + package + verify
#   lanes/lane16/build.sh --compile-only  compile step only
#
# Environment overrides:
#   JDK21_HOME / JAVA_HOME   JDK home (default ~/workspace/.jdk21)
#   NEOFORGE_JAR             patched jar (default: truce-opt copy,
#                            fallback: majium-personal-5in1 copy --
#                            byte-identical, sha256 checked either way)
#   MODULES2                 gradle modules-2 files-2.1 dir
#   OUT_JAR                  output jar path
#   BUILD_DIR                scratch/staging dir
#   SKIP_SHA=1               skip the patched-jar sha256 pin (not advised)
#
# Exit codes: 0 ok; 1 compile or verification failed; 2 setup/input missing.

set -u
set -o pipefail
export LC_ALL=C

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"          # ~/workspace/vexor-wired
VERSION="0.0.2-wired-test"
MOD_ID="vexor"
ENTRY_CLASS="com/arzh/vexor/client/render/host/mc/VexorClientEntry.class"
BUILD_DIR="${BUILD_DIR:-$SCRIPT_DIR/build}"
OUT_JAR="${OUT_JAR:-$ROOT/out/vexor-$VERSION.jar}"
COMPILE_ONLY=0
[ "${1:-}" = "--compile-only" ] && COMPILE_ONLY=1

fail_setup() { echo "ERROR: $*" >&2; exit 2; }
fail_build() { echo "ERROR: $*" >&2; exit 1; }

# ------------------------------------------------------------------ JDK ----
JDK_HOME="${JDK21_HOME:-${JAVA_HOME:-$HOME/workspace/.jdk21}}"
JAVAC="$JDK_HOME/bin/javac"
JAR_TOOL="$JDK_HOME/bin/jar"
JAVAP="$JDK_HOME/bin/javap"
[ -x "$JAVAC" ]    || fail_setup "javac not found at $JAVAC (set JDK21_HOME)"
[ -x "$JAR_TOOL" ] || fail_setup "jar tool not found at $JAR_TOOL"

# ------------------------------------------------------- compile classpath --
# Exact classpath, proven 2026-12-26: with these 8 jars javac resolves
# every external symbol in src/main+src/platform (remaining errors, if
# any, are internal vexor types). Nothing here is bundled into the jar;
# at runtime NeoForge/Minecraft provide all of it.
#
# 1. Patched NeoForge 21.1.268 (ModDev artifact): net.minecraft.*,
#    net.neoforged.neoforge.*, com.mojang.blaze3d.*.
#    NOTE: ~/workspace/majium-base/src-tree/.../neoforge-21.1.268.jar is
#    a DIFFERENT file (22939818 bytes, different sha256) -- do not use.
NEOFORGE_SHA256="eb48fb0bba87a4ab74ea6bb08d0276c3c1311efdf3cb414fb0a7e12bae846c03"
if [ -z "${NEOFORGE_JAR:-}" ]; then
    for cand in \
        "$HOME/workspace/truce-opt/build/moddev/artifacts/neoforge-21.1.268.jar" \
        "$HOME/workspace/majium-personal-5in1/build/moddev/artifacts/neoforge-21.1.268.jar"
    do
        [ -f "$cand" ] && { NEOFORGE_JAR="$cand"; break; }
    done
fi
[ -n "${NEOFORGE_JAR:-}" ] && [ -f "$NEOFORGE_JAR" ] \
    || fail_setup "patched neoforge-21.1.268.jar not found (set NEOFORGE_JAR); no download will be attempted"
if [ "${SKIP_SHA:-}" != "1" ] && command -v sha256sum >/dev/null 2>&1; then
    actual="$(sha256sum "$NEOFORGE_JAR" | awk '{print $1}')"
    [ "$actual" = "$NEOFORGE_SHA256" ] \
        || fail_setup "patched jar sha256 mismatch: $NEOFORGE_JAR is $actual, expected $NEOFORGE_SHA256 (SKIP_SHA=1 to override)"
fi

# 2-8. Cached Gradle modules-2 libraries (hash dirs are part of the path).
MODULES2="${MODULES2:-$HOME/workspace/.build-tools/gradle-home/caches/modules-2/files-2.1}"
LIB_JARS=(
    # net.neoforged.fml.* (@Mod, ModList, ModContainer, FMLPaths, lifecycle)
    "$MODULES2/net.neoforged.fancymodloader/loader/4.0.45/4a0968c2ec6234d58e0a9ed97acafc08cc8f33b5/loader-4.0.45.jar"
    # net.neoforged.bus.api.IEventBus
    "$MODULES2/net.neoforged/bus/8.0.5/5b2d33285ab5d1554e9798ad98c40d6ea3868bd5/bus-8.0.5.jar"
    # net.neoforged.api.distmarker.Dist -- the ONLY local jar containing it;
    # it is absent from the patched jar, the universal jar and loader.
    "$MODULES2/net.neoforged/mergetool/2.0.3/1275202cbbb248f49345cf6787ce299afd9a02fb/mergetool-2.0.3-api.jar"
    # com.mojang.brigadier.Message (supertype reached via Component)
    "$MODULES2/com.mojang/brigadier/1.3.10/d15b53a14cf20fdcaa98f731af5dda654452c010/brigadier-1.3.10.jar"
    # org.lwjgl.BufferUtils
    "$MODULES2/org.lwjgl/lwjgl/3.3.3/29589b5f87ed335a6c7e7ee6a5775f81f97ecb84/lwjgl-3.3.3.jar"
    # org.lwjgl.opengl.GL11..GL33C
    "$MODULES2/org.lwjgl/lwjgl-opengl/3.3.3/2f6b0147078396a58979125a4c947664e98293a/lwjgl-opengl-3.3.3.jar"
    # org.slf4j.Logger / LoggerFactory
    "$MODULES2/org.slf4j/slf4j-api/2.0.9/7cf2726fdcfbc8610f9a71fb3ed639871f315340/slf4j-api-2.0.9.jar"
    # com.mojang.serialization.Keyable (registry getKey supertype)
    "$MODULES2/com.mojang/datafixerupper/8.0.16/67d4de6d7f95d89bcf5862995fb854ebaec02a34/datafixerupper-8.0.16.jar"
)
CP="$NEOFORGE_JAR"
for j in "${LIB_JARS[@]}"; do
    [ -f "$j" ] || fail_setup "cached library missing: $j (no download will be attempted)"
    CP="$CP:$j"
done

# ---------------------------------------------------------------- inputs ---
[ -d "$ROOT/src/main/java" ]     || fail_setup "missing $ROOT/src/main/java"
[ -d "$ROOT/src/platform/java" ] || fail_setup "missing $ROOT/src/platform/java"
[ -f "$ROOT/src/main/resources/META-INF/neoforge.mods.toml" ] \
    || fail_setup "missing $ROOT/src/main/resources/META-INF/neoforge.mods.toml"

echo "== vexor-wired lane16 local build =="
echo "root:     $ROOT"
echo "javac:    $JAVAC ($("$JAVAC" -version 2>&1))"
echo "patched:  $NEOFORGE_JAR"
echo "libs:     ${#LIB_JARS[@]} modules-2 jars under $MODULES2"
echo "version:  $VERSION (stamped into mods.toml at packaging; src untouched)"
echo

# --------------------------------------------------------------- compile ---
CLASSES="$BUILD_DIR/classes"
rm -rf "$CLASSES"
mkdir -p "$CLASSES" || fail_setup "cannot create $CLASSES"
SOURCES_LIST="$BUILD_DIR/sources.txt"
( cd "$ROOT" && find src/main/java src/platform/java -type f -name '*.java' | sort ) \
    > "$SOURCES_LIST"
N_SOURCES="$(wc -l < "$SOURCES_LIST" | tr -d ' ')"
[ "$N_SOURCES" -gt 0 ] || fail_setup "no .java sources found"
echo "-- compile: $N_SOURCES sources (src/main/java + src/platform/java) --"

COMPILE_LOG="$BUILD_DIR/compile.log"
if ( cd "$ROOT" && "$JAVAC" -encoding UTF-8 -proc:none -nowarn \
        -cp "$CP" -d "$CLASSES" @"$SOURCES_LIST" ) >"$COMPILE_LOG" 2>&1; then
    [ -s "$COMPILE_LOG" ] && sed 's/^/  /' "$COMPILE_LOG"
    N_CLASSES="$(find "$CLASSES" -name '*.class' | wc -l | tr -d ' ')"
    echo "COMPILE OK: $N_SOURCES sources -> $N_CLASSES classes"
else
    rc=$?
    echo "COMPILE FAILED (javac exit $rc). Full log: $COMPILE_LOG"
    sed 's/^/  /' "$COMPILE_LOG"
    fail_build "compile failed; packaging not attempted"
fi
[ "$COMPILE_ONLY" = "1" ] && { echo "--compile-only: done"; exit 0; }

# --------------------------------------------------------------- package ---
STAGE="$BUILD_DIR/stage"
rm -rf "$STAGE"
mkdir -p "$STAGE" "$(dirname "$OUT_JAR")" || fail_setup "cannot create staging/output dirs"
cp -a "$CLASSES"/. "$STAGE"/
cp -a "$ROOT/src/main/resources"/. "$STAGE"/
# Same root files the renderer-test jar carried.
for f in LICENSE-VEXOR.txt NOTICE.txt; do
    [ -f "$ROOT/$f" ] && cp -a "$ROOT/$f" "$STAGE/$f"
done

# Stamp version in the STAGED copy only; src/main/resources is not edited.
TOML="$STAGE/META-INF/neoforge.mods.toml"
sed -i -E "s/^version[[:space:]]*=[[:space:]]*\".*\"/version = \"$VERSION\"/" "$TOML"

# Deterministic entry timestamps; sorted explicit file list.
FILE_LIST="$BUILD_DIR/jar-files.txt"
( cd "$STAGE" && find . -type f | sed 's|^\./||' | sort ) > "$FILE_LIST"
rm -f "$OUT_JAR"
( cd "$STAGE" && "$JAR_TOOL" --create --file "$OUT_JAR" \
    --date="2026-01-01T00:00:00Z" @"$FILE_LIST" ) \
    || fail_build "jar packaging failed"
echo "PACKAGED: $OUT_JAR"

# ---------------------------------------------------------------- verify ---
echo "-- verify --"
VERIFY_DIR="$BUILD_DIR/verify"
rm -rf "$VERIFY_DIR"; mkdir -p "$VERIFY_DIR"
ENTRIES="$VERIFY_DIR/entries.txt"
"$JAR_TOOL" tf "$OUT_JAR" > "$ENTRIES" || fail_build "jar tf failed on $OUT_JAR"
N_ENTRIES="$(wc -l < "$ENTRIES" | tr -d ' ')"
N_JAR_CLASSES="$(grep -c '\.class$' "$ENTRIES" || true)"

check() { # check <description> <command...>
    local desc="$1"; shift
    if "$@" >/dev/null 2>&1; then echo "  OK   $desc";
    else echo "  FAIL $desc"; VERIFY_FAILED=1; fi
}
VERIFY_FAILED=0

check "exactly one META-INF/neoforge.mods.toml" \
    test "$(grep -c '^META-INF/neoforge\.mods\.toml$' "$ENTRIES")" = "1"
check "no nested .jar entries" \
    test "$(grep -c '\.jar$' "$ENTRIES" || true)" = "0"
check "entry class present ($ENTRY_CLASS)" \
    grep -qx "$ENTRY_CLASS" "$ENTRIES"
check "pack.mcmeta present" grep -qx 'pack.mcmeta' "$ENTRIES"
check "lang file present" grep -qx 'assets/vexor/lang/en_us.json' "$ENTRIES"
check "no test classes packaged" \
    test "$(grep -c 'Test\.class$\|Tests\.class$' "$ENTRIES" || true)" = "0"

( cd "$VERIFY_DIR" && "$JAR_TOOL" xf "$OUT_JAR" META-INF/neoforge.mods.toml "$ENTRY_CLASS" )
VTOML="$VERIFY_DIR/META-INF/neoforge.mods.toml"
check "mods.toml: exactly one [[mods]]" \
    test "$(grep -c '^\[\[mods\]\]$' "$VTOML")" = "1"
check "mods.toml: modId = \"$MOD_ID\"" \
    grep -Eq "^modId[[:space:]]*=[[:space:]]*\"$MOD_ID\"$" "$VTOML"
check "mods.toml: version = \"$VERSION\"" \
    grep -Eq "^version[[:space:]]*=[[:space:]]*\"$VERSION\"$" "$VTOML"
check "mods.toml: displayTest = \"IGNORE_ALL_VERSION\"" \
    grep -Eq '^displayTest[[:space:]]*=[[:space:]]*"IGNORE_ALL_VERSION"$' "$VTOML"
check "mods.toml: no provides" \
    bash -c "! grep -Eq '^provides' '$VTOML'"
if [ -x "$JAVAP" ]; then
    check "entry class major version 65 (Java 21)" \
        bash -c "'$JAVAP' -v '$VERIFY_DIR/$ENTRY_CLASS' | grep -q 'major version: 65'"
fi

[ "$VERIFY_FAILED" = "0" ] || fail_build "verification failed for $OUT_JAR"
echo "VERIFY OK: $N_ENTRIES entries, $N_JAR_CLASSES classes"
ls -l "$OUT_JAR"
command -v sha256sum >/dev/null 2>&1 && sha256sum "$OUT_JAR"
echo "DONE: $OUT_JAR"
exit 0
