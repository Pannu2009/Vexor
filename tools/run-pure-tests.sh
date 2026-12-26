#!/usr/bin/env bash
# run-pure-tests.sh -- compile + run all pure-Java test harnesses in this module.
#
# Local/personal only. No Minecraft, NeoForge, LWJGL, or network involved.
#
# What it does, all discovered dynamically at run time (nothing hardcoded,
# so new packages/tests -- e.g. .../render/host/ -- are picked up on re-run):
#   1. Finds every .java file under src/main and src/test.
#   2. Excludes, and lists, any file importing net.minecraft.* (detected by
#      grep on import lines) and everything under src/platform/**.
#   3. Compiles the remaining pure-Java main+test sources in one javac call
#      into a fresh temp dir (no stale classes).
#   4. Discovers test harnesses: files under src/test containing
#      "public static void main", derives the FQCN from the package
#      declaration + file name, and runs each with `java -ea`.
#      A harness PASSes iff it exits 0 and prints no line starting with
#      "FAIL" (guards harnesses that report failure but forget to exit 1).
#   5. Prints PASS/FAIL per harness plus a summary.
#
# Usage:
#   tools/run-pure-tests.sh [FILTER ...]
#     With no args, runs every discovered harness. Each FILTER is a
#     substring matched against harness FQCNs; only matches run
#     (compilation always covers all pure sources).
#
# Environment:
#   JAVAC / JAVA            explicit tool paths (highest priority)
#   JAVA_HOME               JDK home; $JAVA_HOME/bin/javac is used
#                           (default fallback: ~/workspace/.jdk21, then PATH)
#   VEXOR_TEST_TIMEOUT      per-harness timeout in seconds (default 120,
#                           0 = no timeout; needs GNU `timeout` if > 0)
#   VEXOR_KEEP_CLASSES=1    keep the compiled-classes temp dir and print it
#
# Exit codes: 0 = compile OK and every run harness passed;
#             1 = compile failed or at least one harness failed;
#             2 = setup problem (no JDK, no sources, no harnesses matched).

set -u
set -o pipefail
export LC_ALL=C

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$ROOT" || exit 2

# ---------------------------------------------------------------- JDK ----
if [ -n "${JAVAC:-}" ]; then
    :
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
elif [ -x "$HOME/workspace/.jdk21/bin/javac" ]; then
    JAVAC="$HOME/workspace/.jdk21/bin/javac"
elif command -v javac >/dev/null 2>&1; then
    JAVAC="$(command -v javac)"
else
    echo "ERROR: no javac found (set JAVAC or JAVA_HOME)" >&2
    exit 2
fi
if [ -z "${JAVA:-}" ]; then
    if [ -x "$(dirname "$JAVAC")/java" ]; then
        JAVA="$(dirname "$JAVAC")/java"
    else
        JAVA="$(command -v java || true)"
    fi
fi
if [ -z "${JAVA:-}" ] || [ ! -x "$JAVA" ]; then
    echo "ERROR: no java runtime found next to $JAVAC (set JAVA)" >&2
    exit 2
fi

TIMEOUT_SECS="${VEXOR_TEST_TIMEOUT:-120}"
case "$TIMEOUT_SECS" in
    ''|*[!0-9]*) echo "ERROR: VEXOR_TEST_TIMEOUT must be a non-negative integer" >&2; exit 2 ;;
esac

echo "== vexor-renderer-host pure-Java tests =="
echo "root:  $ROOT"
echo "javac: $JAVAC ($("$JAVAC" -version 2>&1))"
echo "java:  $JAVA"
echo

# ----------------------------------------------------------- discovery ----
# All candidate sources. src/platform/** is deliberately not a search root;
# it is enumerated separately below only so it can be listed as excluded.
mapfile -t ALL_SOURCES < <(
    find src/main src/test -type f -name '*.java' 2>/dev/null | sort
)
if [ "${#ALL_SOURCES[@]}" -eq 0 ]; then
    echo "ERROR: no .java sources under src/main or src/test" >&2
    exit 2
fi

MC_IMPORT_RE='^[[:space:]]*import[[:space:]]+(static[[:space:]]+)?net\.minecraft\.'

PURE_SOURCES=()
EXCLUDED_MC=()
MAIN_TOTAL=0; MAIN_PURE=0; TEST_TOTAL=0; TEST_PURE=0
for f in "${ALL_SOURCES[@]}"; do
    case "$f" in
        src/main/*) MAIN_TOTAL=$((MAIN_TOTAL + 1)) ;;
        src/test/*) TEST_TOTAL=$((TEST_TOTAL + 1)) ;;
    esac
    if grep -Eq "$MC_IMPORT_RE" "$f"; then
        EXCLUDED_MC+=("$f")
    else
        PURE_SOURCES+=("$f")
        case "$f" in
            src/main/*) MAIN_PURE=$((MAIN_PURE + 1)) ;;
            src/test/*) TEST_PURE=$((TEST_PURE + 1)) ;;
        esac
    fi
done

mapfile -t EXCLUDED_PLATFORM < <(
    find src/platform -type f -name '*.java' 2>/dev/null | sort
)

echo "-- sources --"
echo "main: $MAIN_PURE pure / $MAIN_TOTAL total"
echo "test: $TEST_PURE pure / $TEST_TOTAL total"
echo "compiling: ${#PURE_SOURCES[@]} files"
echo
echo "-- excluded: imports net.minecraft.* (${#EXCLUDED_MC[@]}) --"
if [ "${#EXCLUDED_MC[@]}" -eq 0 ]; then
    echo "  (none)"
else
    printf '  %s\n' "${EXCLUDED_MC[@]}"
fi
echo "-- excluded: src/platform/** (${#EXCLUDED_PLATFORM[@]}) --"
if [ "${#EXCLUDED_PLATFORM[@]}" -eq 0 ]; then
    echo "  (none)"
else
    printf '  %s\n' "${EXCLUDED_PLATFORM[@]}"
fi
echo

if [ "${#PURE_SOURCES[@]}" -eq 0 ]; then
    echo "ERROR: no pure-Java sources left after exclusions" >&2
    exit 2
fi

# Test harnesses: pure test files with a main method. FQCN = package + basename.
HARNESSES=()      # FQCNs to run (after optional filters)
HARNESS_FILES=()  # parallel: source file per FQCN
HELPERS=()        # pure test files without main (compiled, not run)
for f in "${PURE_SOURCES[@]}"; do
    case "$f" in src/test/*) ;; *) continue ;; esac
    if grep -Eq 'public[[:space:]]+static[[:space:]]+void[[:space:]]+main[[:space:]]*\(' "$f"; then
        pkg="$(grep -m1 -E '^[[:space:]]*package[[:space:]]+' "$f" \
               | sed -E 's/^[[:space:]]*package[[:space:]]+([A-Za-z0-9_.]+)[[:space:]]*;.*/\1/')"
        cls="$(basename "$f" .java)"
        if [ -n "$pkg" ]; then fqcn="$pkg.$cls"; else fqcn="$cls"; fi
        HARNESSES+=("$fqcn")
        HARNESS_FILES+=("$f")
    else
        HELPERS+=("$f")
    fi
done

if [ "$#" -gt 0 ]; then
    FILTERED=(); FILTERED_FILES=()
    for i in "${!HARNESSES[@]}"; do
        for pat in "$@"; do
            case "${HARNESSES[$i]}" in
                *"$pat"*) FILTERED+=("${HARNESSES[$i]}"); FILTERED_FILES+=("${HARNESS_FILES[$i]}"); break ;;
            esac
        done
    done
    echo "-- filter: $* --"
    HARNESSES=("${FILTERED[@]:-}")
    HARNESS_FILES=("${FILTERED_FILES[@]:-}")
    # Drop the empty placeholder bash leaves for an empty array expansion.
    if [ "${#HARNESSES[@]}" -eq 1 ] && [ -z "${HARNESSES[0]}" ]; then
        HARNESSES=(); HARNESS_FILES=()
    fi
fi

echo "-- test harnesses discovered (${#HARNESSES[@]}) --"
if [ "${#HARNESSES[@]}" -eq 0 ]; then
    echo "  (none)"
else
    for i in "${!HARNESSES[@]}"; do
        echo "  ${HARNESSES[$i]}  (${HARNESS_FILES[$i]})"
    done
fi
if [ "${#HELPERS[@]}" -gt 0 ]; then
    echo "-- test helper files, no main, compiled only (${#HELPERS[@]}) --"
    printf '  %s\n' "${HELPERS[@]}"
fi
echo

if [ "${#HARNESSES[@]}" -eq 0 ]; then
    echo "ERROR: no test harnesses to run (discovery/filter matched none)" >&2
    echo "SUMMARY: compile not attempted, 0 harnesses run"
    exit 2
fi

# ------------------------------------------------------------- compile ----
CLASSES_DIR="$(mktemp -d "${TMPDIR:-/tmp}/vexor-pure-tests.XXXXXX")" || exit 2
cleanup() {
    if [ "${VEXOR_KEEP_CLASSES:-}" = "1" ]; then
        echo "classes kept at: $CLASSES_DIR"
    else
        rm -rf "$CLASSES_DIR"
    fi
}
trap cleanup EXIT

echo "-- compile --"
echo "\$ javac -encoding UTF-8 -proc:none -d <tmp> (${#PURE_SOURCES[@]} pure sources)"
COMPILE_LOG="$CLASSES_DIR/compile.log"
if "$JAVAC" -encoding UTF-8 -proc:none -d "$CLASSES_DIR/classes" \
        "${PURE_SOURCES[@]}" >"$COMPILE_LOG" 2>&1; then
    if [ -s "$COMPILE_LOG" ]; then
        echo "javac output (warnings):"
        sed 's/^/  /' "$COMPILE_LOG"
    fi
    echo "COMPILE OK (${#PURE_SOURCES[@]} files)"
else
    compile_rc=$?
    echo "COMPILE FAILED (javac exit $compile_rc):"
    sed 's/^/  /' "$COMPILE_LOG"
    echo
    echo "SUMMARY: compile FAILED, 0/${#HARNESSES[@]} harnesses run"
    exit 1
fi
echo

# ----------------------------------------------------------------- run ----
PASSED=0
FAILED=0
FAILED_NAMES=()

for i in "${!HARNESSES[@]}"; do
    fqcn="${HARNESSES[$i]}"
    class_file="$CLASSES_DIR/classes/$(echo "$fqcn" | tr '.' '/').class"
    echo "-- run: $fqcn --"
    if [ ! -f "$class_file" ]; then
        echo "  FAIL $fqcn (no .class produced; class name may differ from file name ${HARNESS_FILES[$i]})"
        FAILED=$((FAILED + 1)); FAILED_NAMES+=("$fqcn")
        echo
        continue
    fi
    run_log="$CLASSES_DIR/run-$i.log"
    if [ "$TIMEOUT_SECS" -gt 0 ] && command -v timeout >/dev/null 2>&1; then
        timeout --kill-after=5s "${TIMEOUT_SECS}s" \
            "$JAVA" -ea -cp "$CLASSES_DIR/classes" "$fqcn" >"$run_log" 2>&1
        rc=$?
    else
        "$JAVA" -ea -cp "$CLASSES_DIR/classes" "$fqcn" >"$run_log" 2>&1
        rc=$?
    fi
    if [ -s "$run_log" ]; then
        sed 's/^/  | /' "$run_log"
    else
        echo "  | (no output)"
    fi
    fail_lines="$(grep -cE '^FAIL([ :]|$)' "$run_log" || true)"
    if [ "$rc" -eq 0 ] && [ "$fail_lines" -eq 0 ]; then
        echo "  PASS $fqcn"
        PASSED=$((PASSED + 1))
    else
        reason="exit $rc"
        [ "$rc" -eq 124 ] && reason="timeout after ${TIMEOUT_SECS}s (exit 124)"
        [ "$fail_lines" -gt 0 ] && reason="$reason, $fail_lines FAIL line(s) in output"
        echo "  FAIL $fqcn ($reason)"
        FAILED=$((FAILED + 1)); FAILED_NAMES+=("$fqcn")
    fi
    echo
done

# ------------------------------------------------------------- summary ----
TOTAL=$((PASSED + FAILED))
echo "== SUMMARY =="
echo "compile: OK (${#PURE_SOURCES[@]} pure files; ${#EXCLUDED_MC[@]} MC-importing + ${#EXCLUDED_PLATFORM[@]} platform excluded)"
echo "harnesses: $PASSED passed, $FAILED failed, $TOTAL total"
if [ "$FAILED" -gt 0 ]; then
    echo "failed:"
    printf '  %s\n' "${FAILED_NAMES[@]}"
    exit 1
fi
echo "ALL PASS"
exit 0
