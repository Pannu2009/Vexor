# screen — design note (2026-12-26)

Behaviour source: user spec only (search box, sidebar categories, option rows,
apply/done, presets Fastest/Balanced/Best Video, FPS overlay toggle; overlay
top-right with current/average/min FPS, CPU %, RAM used/max). No Sodium/Majium
code, assets, text, layout constants, or names consulted. Only
`docs/OLD-NAME-LIST.txt` was checked for identifier collisions: `Preset`
collides, so the type is `QualityPreset`; the six architecture names
(`SettingsScreen`, `CategoryRail`, `OptionRow`, `PresetDeck`, `PerfOverlay`,
`PerfSampler`) do not appear in the old list.

## Shape

- `OptionCatalog` — pure data: categories and options (toggle / stepped
  slider / choice list), each with an id, lang key, category, range/choices,
  and a default. Search is a case-insensitive substring match over the
  option's label key suffix and id, so filtering works before localisation.
- `SettingsAccess` — the binding contract: typed get/set by option id.
  `core.VexorSettings` (owned by the core part) is expected to be adapted to
  this interface by the platform layer; screen never touches config files.
  `DraftSettings` is an in-memory `SettingsAccess` holding edits until Apply.
- `PresetDeck` / `QualityPreset` — three named value bundles
  (FASTEST / BALANCED / BEST_VIDEO) applied through `SettingsAccess`.
  Values are chosen from first principles (chunk counts scale with the square
  of render distance; particle/cloud/shadow costs are per-frame fill), and
  each value is commented where it is defined.
- `CategoryRail` — left sidebar list; plain component with its own
  hit-testing, rendered by the screen. Not a Minecraft widget subclass, so
  the layout math is ours and unit-testable in principle.
- `OptionRow` — one option: label left, control right (toggle pill, slider
  track, or choice cycler). Own geometry, own drawing via `GuiGraphics`
  fills and font text; no textures, no copied assets.
- `SettingsScreen` — Minecraft `Screen`: search `EditBox` on top, rail on
  the left, scrolling rows on the right, preset buttons, Apply and Done.
  Edits go to a draft; Apply commits draft → live settings and stays open;
  Done commits and closes; Esc discards unapplied edits.
- `PerfSampler` — pure Java. Ring buffer of recent frame durations
  (default window 240 frames ≈ 4 s at 60 FPS, chosen so min-FPS reflects a
  hitch, not a single frame, while staying responsive). Current FPS from
  the last frame, average from mean frame time, min from the slowest frame
  in the window. CPU % from `com.sun.management.OperatingSystemMXBean`
  process load when available, else reported as unknown (-1). RAM from
  `Runtime` total/free/max. Clock and CPU/RAM sources are injectable for
  tests.
- `PerfOverlay` — draws the sampler readout top-right in a translucent box
  sized from the text. Visibility is the `perf_overlay` option.

## Why this differs from a typical Sodium-style design

Options are data in a catalog with a generic row renderer, not a tree of
per-option widget classes; presets are value bundles over the same catalog;
the screen edits a draft copy with explicit apply/discard semantics; the perf
sampler is a standalone pure-Java component with injectable sources. Layout
numbers (rail width, row height, margins) are derived in comments from font
height and minimum click targets, not copied.

## Known gaps

- Compile unverified: no JDK/Minecraft jars in this environment at writing
  time. Minecraft API surface used is listed in the part report.
- `core.VexorSettings` adapter is platform/core's job; screen binds through
  `SettingsAccess` only.
- Slider drag uses click-to-set plus arrow keys; no smooth drag capture.
- Scrolling is wheel + clamp; no scrollbar thumb dragging.
- Overlay CPU % is process load, not per-core; unknown on JVMs without the
  com.sun MXBean.
