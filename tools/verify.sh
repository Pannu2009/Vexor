#!/usr/bin/env bash
# Compile the pure-Java tree + tests, compile draw/gl if LWJGL jars are
# provided, run every test harness, and run the audit self-check.
# Usage:
#   JAVA_HOME=/path/to/jdk21 LWJGL_JARS=/path/lwjgl.jar:/path/lwjgl-opengl.jar \
#       bash tools/verify.sh
# Without LWJGL_JARS the draw/gl package is excluded and that exclusion is
# printed loudly. The 5 Minecraft-dependent files are always excluded
# (no Minecraft jars in this tree; see GAPS.md):
#   client/render/screen/CategoryRail.java
#   client/render/screen/OptionRow.java
#   client/render/screen/PerfOverlay.java
#   client/render/screen/SettingsScreen.java
#   client/render/textbatch/mc/MinecraftTextAdapter.java
# Fails loudly on any error.
set -euo pipefail
cd "$(dirname "$0")/.."
JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
find src/main/java src/test/java -name '*.java' \
  | grep -vE 'screen/(CategoryRail|OptionRow|PerfOverlay|SettingsScreen)\.java|textbatch/mc/MinecraftTextAdapter\.java' \
  > "$OUT/sources.txt"
if [ -n "${LWJGL_JARS:-}" ]; then
  echo "LWJGL jars: $LWJGL_JARS (draw/gl included)"
  "$JAVAC" -cp "$LWJGL_JARS" -d "$OUT/classes" @"$OUT/sources.txt"
else
  echo "WARNING: LWJGL_JARS not set — draw/gl EXCLUDED from compile" >&2
  grep -v 'draw/gl/' "$OUT/sources.txt" > "$OUT/pure.txt"
  "$JAVAC" -d "$OUT/classes" @"$OUT/pure.txt"
fi
echo "COMPILE_OK $(wc -l < "$OUT/sources.txt") source files in scope"
fail=0
for class in $(cd "$OUT/classes" && find . -name '*Test*.class' | grep -v '\$' \
    | sed 's|^\./||;s|/|.|g;s|\.class$||' | sort); do
  echo "-- $class"
  "$JAVA" -cp "$OUT/classes" "$class" | tail -1 || fail=1
done
python3 tools/selfcheck.py
[ "$fail" -eq 0 ] && echo "VERIFY_OK" || { echo "VERIFY_FAILED" >&2; exit 1; }
