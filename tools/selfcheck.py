#!/usr/bin/env python3
"""VEXOR audit self-check. Stdlib only. Run from repo root:

    python3 tools/selfcheck.py

Reports type/method name overlap against the bundled identifier lists
(docs/OLD-NAME-LIST.txt, docs/OLD-METHOD-LIST.txt — names only, extracted
for collision checking; no old code is read by this script), string and
stub sweeps, asset validation (lang keys, shader uniform/attribute names
vs bridge strings), and file/line counts. Similarity numbers are not a
licence clearance; they are measurements for a human auditor.
Exit code 1 if any hard check fails.
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "src"
failures = []


def read(p):
    return p.read_text(errors="ignore")


def java_files(base):
    return sorted(base.rglob("*.java"))


def type_names(files):
    names = set()
    for p in files:
        names |= set(re.findall(
            r"\b(?:class|interface|enum|record)\s+([A-Z][A-Za-z0-9_]*)", read(p)))
    return names


def method_names(files):
    names = set()
    for p in files:
        names |= set(re.findall(
            r"\b(?:public|private|protected)\s+"
            r"(?:static\s+|final\s+|synchronized\s+)*"
            r"[\w<>\[\], ?]+\s+([a-z][A-Za-z0-9_]*)\s*\(", read(p)))
    return names


def check(label, ok, detail=""):
    print(f"[{'PASS' if ok else 'FAIL'}] {label}" + (f" — {detail}" if detail else ""))
    if not ok:
        failures.append(label)


def main():
    main_files = java_files(SRC / "main/java")
    test_files = java_files(SRC / "test/java")
    old_types = set((ROOT / "docs/OLD-NAME-LIST.txt").read_text().split())
    old_methods = set((ROOT / "docs/OLD-METHOD-LIST.txt").read_text().split())
    new_types = type_names(main_files)
    new_methods = method_names(main_files)
    shared_types = sorted(new_types & old_types)
    shared_methods = sorted(new_methods & old_methods)
    print(f"main files={len(main_files)} test files={len(test_files)}")
    print(f"main lines={sum(len(read(p).splitlines()) for p in main_files)} "
          f"test lines={sum(len(read(p).splitlines()) for p in test_files)}")
    print(f"type names: new={len(new_types)} shared={len(shared_types)} "
          f"overlap={len(shared_types) / max(len(new_types),1) * 100:.1f}% {shared_types}")
    print(f"method names: new={len(new_methods)} shared={len(shared_methods)} "
          f"overlap={len(shared_methods) / max(len(new_methods),1) * 100:.1f}%")
    print(f"shared methods: {shared_methods}")
    check("type-name overlap is zero", not shared_types)

    dupes = sorted({p.stem for p in main_files
                    if [q.stem for q in main_files].count(p.stem) > 1})
    check("no duplicate simple type names", not dupes, str(dupes))

    # Code only: docs (LICENCE-LOG.md etc.) may name upstream parts
    # factually; no upstream name may appear in Java source.
    banned = ["sodium", "majium", "lithium", "modernfix", "moreculling",
              "noisium", "scalablelux", "flowsched", "ferritecore",
              "clumps", "fastsuite", "immediatelyfast", "immersive",
              "fabric", "frapi", "jellysquid"]
    hits = [f"{p.relative_to(ROOT)}:{word}"
            for p in java_files(SRC) for word in banned
            if word in read(p).lower()]
    check("banned-string sweep clean", not hits, str(hits))

    stubs = [str(p.relative_to(ROOT)) for p in java_files(SRC)
             if "UnsupportedOperationException" in read(p)]
    check("no UnsupportedOperationException stubs", not stubs, str(stubs))

    empty = [str(p.relative_to(ROOT)) for p in SRC.rglob("*")
             if p.is_file() and p.stat().st_size == 0]
    check("no empty files", not empty, str(empty))

    # Lang validation: json parses; referenced keys exist; no orphan keys.
    lang_path = SRC / "main/resources/assets/vexor/lang/en_us.json"
    lang = json.loads(read(lang_path))
    screen_text = "\n".join(read(p) for p in main_files if "screen" in str(p))
    referenced = set(re.findall(r'"(vexor\.screen\.[a-z0-9_.]+)"', screen_text))
    referenced = {k for k in referenced if not k.endswith(".")}
    catalog = read(SRC / "main/java/com/arzh/vexor/client/render/screen/OptionCatalog.java")
    option_ids = set(re.findall(r'new Option\("([a-z_]+)"', catalog)) or \
        set(re.findall(r'"(render_distance|simulation_distance|biome_blend|clouds|'
                       r'fancy_leaves|smooth_lighting|entity_shadows|mipmap_levels|'
                       r'particles|weather_effects|vignette|frame_cap|vsync|'
                       r'occlusion_culling|bake_workers|perf_overlay|gui_scale)"', catalog))
    referenced |= {f"vexor.screen.option.{i}" for i in option_ids}
    missing = sorted(referenced - set(lang))
    orphans = sorted(set(lang) - referenced)
    check("lang json parses and referenced keys exist", not missing, f"missing={missing}")
    check("no orphan lang keys", not orphans, f"orphans={orphans}")

    # Shader vs bridge: every GLSL uniform is resolved by the bridge, and
    # attribute locations in GLSL match bridge LOC_* constants in order.
    shader_dir = SRC / "main/resources/assets/vexor/shaders/core"
    glsl = "\n".join(read(p) for p in sorted(shader_dir.glob("*.?sh")))
    uniforms = sorted(set(re.findall(r"uniform\s+\w+\s+(\w+);", glsl)))
    bridge = read(SRC / "main/java/com/arzh/vexor/client/render/draw/gl/LwjglTerrainBridge.java")
    unresolved = [u for u in uniforms if f'"{u}"' not in bridge]
    check("all shader uniforms resolved in bridge", not unresolved,
          f"uniforms={uniforms} unresolved={unresolved}")
    locations = sorted(set(int(n) for n in
                           re.findall(r"layout\(location\s*=\s*(\d+)\)", glsl)))
    check("shader attribute locations are 0..6 contiguous",
          locations == list(range(7)), str(locations))

    print("RESULT:", "FAIL " + ", ".join(failures) if failures else "ALL HARD CHECKS PASS")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
