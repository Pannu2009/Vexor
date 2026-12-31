package com.arzh.vexor.chronicextra;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure model behind the ChronicExtra settings screen: four sections
 * (Performance / Memory / Compatibility / Diagnostics), the rows in each,
 * and what activating a row does to {@link ChronicExtraOptions}. The
 * NeoForge screen only renders rows and forwards clicks, so section
 * contents, cycling and safe-mode behaviour are unit-testable without
 * Minecraft. Rows the screen must handle itself (vanilla options, refresh)
 * are marked {@link Kind#SCREEN} and {@link #activate} leaves them alone.
 */
public final class ChronicExtraScreenModel {

    public enum Section {
        PERFORMANCE("Performance"),
        MEMORY("Memory"),
        COMPATIBILITY("Compatibility"),
        DIAGNOSTICS("Diagnostics");
        public final String title;
        Section(String title) { this.title = title; }
    }

    public enum Kind { TOGGLE, CYCLE, INFO, SCREEN }

    /** One settings row. {@code requiresRestart} rows are read at startup. */
    public record Row(String id, Section section, Kind kind, String label,
                      boolean requiresRestart) {
        public boolean actionable() { return kind == Kind.TOGGLE || kind == Kind.CYCLE; }
    }

    /** Result of activating a row: what changed, for save/rebuild decisions. */
    public record Activation(boolean changed, boolean requiresRestart) {
        static final Activation NONE = new Activation(false, false);
    }

    /**
     * Per-setting metadata for a Sodium-style layout (name/value columns,
     * tooltip, search, reset button, slider bounds) without changing any
     * stored value. {@code name} and {@code tooltip} are literal English:
     * there are no lang keys for these rows, so do not pass them to
     * {@code Component.translatable}. {@code valueLabel} mirrors the value
     * part of {@link Row#label} (empty for INFO/SCREEN rows).
     * {@code min}/{@code max}/{@code step} describe the values the UI cycle
     * offers and are null when not numeric or not evenly stepped (discrete
     * lists such as heap budget); hand-edited config values outside them
     * still load, clamped only by {@code ChronicExtraOptions.sanitize()}.
     * {@code isDefault} compares the <em>stored</em> value, so safe mode
     * forcing a different effective value does not mark a row non-default.
     * {@code resettable} is false for INFO/SCREEN (vanilla) rows.
     */
    public record Metadata(String id, Section section, Kind kind, String name,
                           String valueLabel, String tooltip,
                           List<String> searchKeywords, boolean requiresRestart,
                           String defaultValueLabel, boolean isDefault,
                           Integer min, Integer max, Integer step,
                           boolean resettable) {
        public boolean actionable() { return kind == Kind.TOGGLE || kind == Kind.CYCLE; }
    }

    private ChronicExtraScreenModel() {}

    public static List<Row> rows(Section section, ChronicExtraOptions o) {
        return switch (section) {
            case PERFORMANCE -> List.of(
                    row("chronicx_mode", section, Kind.CYCLE, true,
                            "ChronicX renderer: " + o.chronicx.mode
                                    + (o.safeMode() ? " (safe mode: off)" : "")),
                    row("workers", section, Kind.CYCLE, true,
                            "ChronicX workers: " + (o.chronicx.workerThreads == 0
                                    ? "Auto" : o.chronicx.workerThreads)
                                    + (o.safeMode() ? " (safe mode: 1)" : "")),
                    row("upload_budget", section, Kind.CYCLE, true,
                            "Chunk upload budget: " + o.chronicx.uploadBudgetMs + " ms/frame"),
                    row("snapshot_budget", section, Kind.CYCLE, true,
                            "Snapshot budget: " + o.chronicx.snapshotBudgetMs + " ms/frame"),
                    row("entity_distance", section, Kind.CYCLE, false,
                            "Entity/block-entity distance: "
                                    + (o.performance.entityRenderDistance == 0
                                            ? "No limit"
                                            : o.performance.entityRenderDistance + " blocks")),
                    row("spawn_chunks", section, Kind.TOGGLE, false,
                            "Disable spawn chunks: " + onOff(o.performance.disableSpawnChunks)),
                    row("leaves", section, Kind.CYCLE, false,
                            "Leaves quality: " + o.quality.leavesQuality),
                    row("vignette", section, Kind.TOGGLE, false,
                            "Vignette: " + onOff(o.quality.enableVignette)),
                    row("weather", section, Kind.TOGGLE, false,
                            "Weather render: " + onOff(o.extra.weatherRender)),
                    row("hide_toasts", section, Kind.TOGGLE, false,
                            "Hide toasts: " + onOff(o.extra.hideToasts)),
                    row("vanilla_render_distance", section, Kind.SCREEN, false,
                            "Render distance (vanilla)"),
                    row("vanilla_particles", section, Kind.SCREEN, false,
                            "Particles (vanilla)"),
                    row("vanilla_clouds", section, Kind.SCREEN, false,
                            "Clouds (vanilla)"));
            case MEMORY -> List.of(
                    row("brain_enabled", section, Kind.TOGGLE, true,
                            "ChronicBrain: " + onOff(o.memory.brainEnabled)),
                    row("brain_observe_only", section, Kind.TOGGLE, true,
                            "Brain actions: " + (o.effectiveBrainObserveOnly()
                                    ? "observe-only" : "active")
                                    + (o.safeMode() && !o.memory.brainObserveOnly
                                            ? " (safe mode)" : "")),
                    row("brain_aggressiveness", section, Kind.CYCLE, true,
                            "Brain aggressiveness: " + o.memory.brainAggressiveness),
                    row("heap_budget", section, Kind.CYCLE, true,
                            "Heap budget: " + (o.memory.heapBudgetMb == 0
                                    ? "Auto" : o.memory.heapBudgetMb + " MB")),
                    row("derived_cache", section, Kind.CYCLE, true,
                            "Derived-data cache: " + o.memory.derivedCacheMb + " MB"),
                    row("disk_cache", section, Kind.TOGGLE, true,
                            "Disk cache (derived data only): "
                                    + onOff(o.memory.diskCacheEnabled)));
            case COMPATIBILITY -> List.of(
                    row("safe_mode", section, Kind.TOGGLE, true,
                            "Safe mode: " + onOff(o.compatibility.safeMode)),
                    row("compat_effective", section, Kind.INFO, false,
                            "Effective renderer: " + o.effectiveChronicXMode()
                                    + ", workers: " + o.effectiveWorkerThreads()
                                    + (o.effectiveWorkerThreads() == 0 ? " (auto)" : "")),
                    row("compat_fallback", section, Kind.INFO, false,
                            "ChronicX failure falls back to vanilla per layer"),
                    row("compat_incompatible", section, Kind.INFO, false,
                            "Standalone Sodium / Iris / Embeddium: remove them"),
                    row("compat_override", section, Kind.INFO, false,
                            "Dev override: -Dvexor.chronicx.mode=off|observe|suppress"));
            case DIAGNOSTICS -> List.of(
                    row("overlay_enabled", section, Kind.TOGGLE, false,
                            "FPS overlay: " + onOff(o.overlay.enabled)),
                    row("overlay_corner", section, Kind.CYCLE, false,
                            "Overlay corner: " + cornerLabel(o.overlay.corner)),
                    row("overlay_scale", section, Kind.CYCLE, false,
                            "Overlay size: " + o.overlay.scalePercent + "%"),
                    row("overlay_cpu", section, Kind.TOGGLE, false,
                            "Overlay CPU: " + onOff(o.overlay.showCpu)),
                    row("overlay_memory", section, Kind.TOGGLE, false,
                            "Overlay memory: " + onOff(o.overlay.showMemory)),
                    row("diagnostics_verbose", section, Kind.TOGGLE, false,
                            "Verbose diagnostics (per-cache lines): "
                                    + onOff(o.diagnostics.verbose)),
                    row("diagnostics_refresh", section, Kind.SCREEN, false,
                            "Refresh diagnostics"));
        };
    }

    /**
     * Apply a click on {@code rowId}. Toggles flip, cycles advance one step
     * (wrapping). INFO/SCREEN/unknown rows change nothing. Caller saves.
     */
    public static Activation activate(String rowId, ChronicExtraOptions o) {
        switch (rowId) {
            case "chronicx_mode" -> {
                o.chronicx.mode = switch (o.chronicx.mode) {
                    case "suppress" -> "observe";
                    case "observe" -> "off";
                    default -> "suppress";
                };
                return changed(true);
            }
            case "workers" -> {
                o.chronicx.workerThreads = (o.chronicx.workerThreads + 1) % 5;
                return changed(true);
            }
            case "upload_budget" -> {
                o.chronicx.uploadBudgetMs =
                        o.chronicx.uploadBudgetMs >= 8 ? 1 : o.chronicx.uploadBudgetMs * 2;
                return changed(true);
            }
            case "snapshot_budget" -> {
                o.chronicx.snapshotBudgetMs =
                        o.chronicx.snapshotBudgetMs >= 8 ? 1 : o.chronicx.snapshotBudgetMs * 2;
                return changed(true);
            }
            case "entity_distance" -> {
                int v = o.performance.entityRenderDistance;
                o.performance.entityRenderDistance = v >= 128 ? 0 : v + 16;
                return changed(false);
            }
            case "spawn_chunks" -> {
                o.performance.disableSpawnChunks = !o.performance.disableSpawnChunks;
                return changed(false);
            }
            case "leaves" -> {
                ChronicExtraOptions.LeavesQuality[] v =
                        ChronicExtraOptions.LeavesQuality.values();
                o.quality.leavesQuality =
                        v[(o.quality.leavesQuality.ordinal() + 1) % v.length];
                return changed(false);
            }
            case "vignette" -> {
                o.quality.enableVignette = !o.quality.enableVignette;
                return changed(false);
            }
            case "weather" -> {
                o.extra.weatherRender = !o.extra.weatherRender;
                return changed(false);
            }
            case "hide_toasts" -> {
                o.extra.hideToasts = !o.extra.hideToasts;
                return changed(false);
            }
            case "brain_enabled" -> {
                o.memory.brainEnabled = !o.memory.brainEnabled;
                return changed(true);
            }
            case "brain_observe_only" -> {
                o.memory.brainObserveOnly = !o.memory.brainObserveOnly;
                return changed(true);
            }
            case "brain_aggressiveness" -> {
                o.memory.brainAggressiveness = switch (o.memory.brainAggressiveness) {
                    case "GENTLE" -> "BALANCED";
                    case "BALANCED" -> "SURVIVAL";
                    default -> "GENTLE";
                };
                return changed(true);
            }
            case "heap_budget" -> {
                o.memory.heapBudgetMb = switch (o.memory.heapBudgetMb) {
                    case 0 -> 1024;
                    case 1024 -> 2048;
                    case 2048 -> 3072;
                    case 3072 -> 4096;
                    case 4096 -> 6144;
                    case 6144 -> 8192;
                    default -> 0;
                };
                return changed(true);
            }
            case "derived_cache" -> {
                o.memory.derivedCacheMb = switch (o.memory.derivedCacheMb) {
                    case 8 -> 16;
                    case 16 -> 32;
                    case 32 -> 64;
                    case 64 -> 128;
                    default -> 8;
                };
                return changed(true);
            }
            case "disk_cache" -> {
                o.memory.diskCacheEnabled = !o.memory.diskCacheEnabled;
                return changed(true);
            }
            case "safe_mode" -> {
                o.compatibility.safeMode = !o.compatibility.safeMode;
                return changed(true);
            }
            case "overlay_enabled" -> {
                o.overlay.enabled = !o.overlay.enabled;
                return changed(false);
            }
            case "overlay_corner" -> {
                ChronicExtraOptions.OverlaySettings.Corner[] v =
                        ChronicExtraOptions.OverlaySettings.Corner.values();
                ChronicExtraOptions.OverlaySettings.Corner cur = o.overlay.corner == null
                        ? ChronicExtraOptions.OverlaySettings.Corner.TOP_RIGHT
                        : o.overlay.corner;
                o.overlay.corner = v[(cur.ordinal() + 1) % v.length];
                return changed(false);
            }
            case "overlay_scale" -> {
                o.overlay.scalePercent = o.overlay.scalePercent >= 200
                        ? 50 : o.overlay.scalePercent + 10;
                return changed(false);
            }
            case "overlay_cpu" -> {
                o.overlay.showCpu = !o.overlay.showCpu;
                return changed(false);
            }
            case "overlay_memory" -> {
                o.overlay.showMemory = !o.overlay.showMemory;
                return changed(false);
            }
            case "diagnostics_verbose" -> {
                o.diagnostics.verbose = !o.diagnostics.verbose;
                return changed(false);
            }
            default -> {
                return Activation.NONE;
            }
        }
    }

    /** Every row in section order, for a single scrolling/searchable list. */
    public static List<Row> allRows(ChronicExtraOptions o) {
        List<Row> all = new ArrayList<>();
        for (Section s : Section.values()) all.addAll(rows(s, o));
        return List.copyOf(all);
    }

    /** Metadata for a row, or {@code null} for an unknown id. */
    public static Metadata metadata(Row row, ChronicExtraOptions o) {
        return row == null ? null : metadata(row.id(), o);
    }

    /** Metadata for {@code rowId}, or {@code null} for an unknown id. */
    public static Metadata metadata(String rowId, ChronicExtraOptions o) {
        if (rowId == null || o == null) return null;
        ChronicExtraOptions d = ChronicExtraOptions.defaults();
        return switch (rowId) {
            case "chronicx_mode" -> meta(rowId, Section.PERFORMANCE, Kind.CYCLE,
                    "ChronicX renderer",
                    o.chronicx.mode + (o.safeMode() ? " (safe mode: off)" : ""),
                    "Terrain renderer. Suppress hides vanilla terrain under ChronicX, "
                            + "observe runs ChronicX without taking over, off is plain "
                            + "vanilla. Applies after restart; safe mode forces off "
                            + "without changing this stored value.",
                    List.of("renderer", "terrain", "chunks", "meshing", "video",
                            "graphics", "suppress", "observe"),
                    true, d.chronicx.mode, d.chronicx.mode.equals(o.chronicx.mode),
                    null, null, null);
            case "workers" -> meta(rowId, Section.PERFORMANCE, Kind.CYCLE,
                    "ChronicX workers",
                    (o.chronicx.workerThreads == 0 ? "Auto" : o.chronicx.workerThreads)
                            + (o.safeMode() ? " (safe mode: 1)" : ""),
                    "Threads that build chunk meshes. Auto picks from your CPU. "
                            + "Applies after restart; safe mode forces 1 without "
                            + "changing this stored value.",
                    List.of("threads", "cpu", "meshing", "chunk building", "parallel"),
                    true, "Auto", o.chronicx.workerThreads == d.chronicx.workerThreads,
                    0, 4, 1);
            case "upload_budget" -> meta(rowId, Section.PERFORMANCE, Kind.CYCLE,
                    "Chunk upload budget", o.chronicx.uploadBudgetMs + " ms/frame",
                    "Most time per frame spent uploading finished chunk meshes to "
                            + "the GPU. Higher loads chunks faster but can stutter. "
                            + "Applies after restart.",
                    List.of("upload", "gpu", "frame", "stutter", "chunk loading"),
                    true, d.chronicx.uploadBudgetMs + " ms/frame",
                    o.chronicx.uploadBudgetMs == d.chronicx.uploadBudgetMs,
                    1, 8, null);
            case "snapshot_budget" -> meta(rowId, Section.PERFORMANCE, Kind.CYCLE,
                    "Snapshot budget", o.chronicx.snapshotBudgetMs + " ms/frame",
                    "Most time per frame spent copying chunk data for the meshing "
                            + "workers. Applies after restart.",
                    List.of("snapshot", "copy", "frame", "chunk loading"),
                    true, d.chronicx.snapshotBudgetMs + " ms/frame",
                    o.chronicx.snapshotBudgetMs == d.chronicx.snapshotBudgetMs,
                    1, 8, null);
            case "entity_distance" -> meta(rowId, Section.PERFORMANCE, Kind.CYCLE,
                    "Entity/block-entity distance",
                    o.performance.entityRenderDistance == 0 ? "No limit"
                            : o.performance.entityRenderDistance + " blocks",
                    "Entities and block entities farther than this are not drawn. "
                            + "No limit draws everything vanilla would.",
                    List.of("entity", "block entity", "distance", "culling", "mobs"),
                    false, d.performance.entityRenderDistance + " blocks",
                    o.performance.entityRenderDistance
                            == d.performance.entityRenderDistance,
                    0, 128, 16);
            case "spawn_chunks" -> meta(rowId, Section.PERFORMANCE, Kind.TOGGLE,
                    "Disable spawn chunks", onOff(o.performance.disableSpawnChunks),
                    "Stops the spawn area staying loaded, saving memory and tick time.",
                    List.of("spawn", "chunks", "memory", "tick"),
                    false, onOff(d.performance.disableSpawnChunks),
                    o.performance.disableSpawnChunks == d.performance.disableSpawnChunks,
                    null, null, null);
            case "leaves" -> meta(rowId, Section.PERFORMANCE, Kind.CYCLE,
                    "Leaves quality", String.valueOf(o.quality.leavesQuality),
                    "Fancy leaves are see-through and slower, fast leaves are solid. "
                            + "Default follows the vanilla graphics setting.",
                    List.of("leaves", "trees", "fancy", "fast", "graphics", "quality"),
                    false, String.valueOf(d.quality.leavesQuality),
                    o.quality.leavesQuality == d.quality.leavesQuality,
                    null, null, null);
            case "vignette" -> meta(rowId, Section.PERFORMANCE, Kind.TOGGLE,
                    "Vignette", onOff(o.quality.enableVignette),
                    "Dark shading at the edges of the screen.",
                    List.of("vignette", "dark edges", "overlay", "graphics"),
                    false, onOff(d.quality.enableVignette),
                    o.quality.enableVignette == d.quality.enableVignette,
                    null, null, null);
            case "weather" -> meta(rowId, Section.PERFORMANCE, Kind.TOGGLE,
                    "Weather render", onOff(o.extra.weatherRender),
                    "Draws rain and snow. Turning it off does not change the weather, "
                            + "only how it looks.",
                    List.of("weather", "rain", "snow", "particles"),
                    false, onOff(d.extra.weatherRender),
                    o.extra.weatherRender == d.extra.weatherRender,
                    null, null, null);
            case "hide_toasts" -> meta(rowId, Section.PERFORMANCE, Kind.TOGGLE,
                    "Hide toasts", onOff(o.extra.hideToasts),
                    "Hides the pop-up notifications in the corner, such as "
                            + "advancement and recipe toasts.",
                    List.of("toasts", "notifications", "popups", "advancements"),
                    false, onOff(d.extra.hideToasts),
                    o.extra.hideToasts == d.extra.hideToasts,
                    null, null, null);
            case "vanilla_render_distance" -> screenMeta(rowId, "Render distance (vanilla)",
                    "Vanilla render distance, in chunks. Handled by the screen; "
                            + "not stored in vexor-options.json.",
                    List.of("render distance", "chunks", "view distance", "vanilla"));
            case "vanilla_particles" -> screenMeta(rowId, "Particles (vanilla)",
                    "Vanilla particle amount. Handled by the screen; "
                            + "not stored in vexor-options.json.",
                    List.of("particles", "effects", "vanilla"));
            case "vanilla_clouds" -> screenMeta(rowId, "Clouds (vanilla)",
                    "Vanilla cloud style. Handled by the screen; "
                            + "not stored in vexor-options.json.",
                    List.of("clouds", "sky", "vanilla"));
            case "brain_enabled" -> meta(rowId, Section.MEMORY, Kind.TOGGLE,
                    "ChronicBrain", onOff(o.memory.brainEnabled),
                    "Watches memory and frame pressure and trims caches when needed. "
                            + "Applies after restart.",
                    List.of("brain", "memory", "ram", "cache", "pressure"),
                    true, onOff(d.memory.brainEnabled),
                    o.memory.brainEnabled == d.memory.brainEnabled,
                    null, null, null);
            case "brain_observe_only" -> meta(rowId, Section.MEMORY, Kind.TOGGLE,
                    "Brain actions",
                    (o.effectiveBrainObserveOnly() ? "observe-only" : "active")
                            + (o.safeMode() && !o.memory.brainObserveOnly
                                    ? " (safe mode)" : ""),
                    "Observe-only watches and reports but changes nothing; active "
                            + "lets ChronicBrain trim caches under pressure. Applies "
                            + "after restart; safe mode forces observe-only without "
                            + "changing this stored value.",
                    List.of("brain", "observe", "active", "memory", "ram"),
                    true, "observe-only",
                    o.memory.brainObserveOnly == d.memory.brainObserveOnly,
                    null, null, null);
            case "brain_aggressiveness" -> meta(rowId, Section.MEMORY, Kind.CYCLE,
                    "Brain aggressiveness", o.memory.brainAggressiveness,
                    "How hard ChronicBrain pushes back when memory is tight. "
                            + "Survival is the most aggressive. Applies after restart.",
                    List.of("brain", "aggressiveness", "gentle", "balanced",
                            "survival", "memory"),
                    true, d.memory.brainAggressiveness,
                    d.memory.brainAggressiveness.equals(o.memory.brainAggressiveness),
                    null, null, null);
            case "heap_budget" -> meta(rowId, Section.MEMORY, Kind.CYCLE,
                    "Heap budget",
                    o.memory.heapBudgetMb == 0 ? "Auto" : o.memory.heapBudgetMb + " MB",
                    "Memory budget ChronicBrain plans around. Auto uses the heap "
                            + "Minecraft was started with. Applies after restart.",
                    List.of("heap", "memory", "ram", "budget", "mb"),
                    true, "Auto", o.memory.heapBudgetMb == d.memory.heapBudgetMb,
                    0, 8192, null);
            case "derived_cache" -> meta(rowId, Section.MEMORY, Kind.CYCLE,
                    "Derived-data cache", o.memory.derivedCacheMb + " MB",
                    "Memory kept for data rebuilt from the world, such as meshes. "
                            + "Smaller saves RAM, bigger rebuilds less. "
                            + "Applies after restart.",
                    List.of("cache", "memory", "ram", "derived", "mb"),
                    true, d.memory.derivedCacheMb + " MB",
                    o.memory.derivedCacheMb == d.memory.derivedCacheMb,
                    8, 128, null);
            case "disk_cache" -> meta(rowId, Section.MEMORY, Kind.TOGGLE,
                    "Disk cache (derived data only)", onOff(o.memory.diskCacheEnabled),
                    "Keeps derived data on disk so it survives restarts. "
                            + "Applies after restart.",
                    List.of("disk", "cache", "storage", "derived"),
                    true, onOff(d.memory.diskCacheEnabled),
                    o.memory.diskCacheEnabled == d.memory.diskCacheEnabled,
                    null, null, null);
            case "safe_mode" -> meta(rowId, Section.COMPATIBILITY, Kind.TOGGLE,
                    "Safe mode", onOff(o.compatibility.safeMode),
                    "Panic switch: vanilla terrain rendering, one meshing worker and "
                            + "observe-only ChronicBrain. Your stored settings are kept "
                            + "and come back when safe mode is turned off. "
                            + "Applies after restart.",
                    List.of("safe mode", "compatibility", "fallback", "vanilla",
                            "crash", "panic"),
                    true, onOff(d.compatibility.safeMode),
                    o.compatibility.safeMode == d.compatibility.safeMode,
                    null, null, null);
            case "compat_effective" -> infoMeta(rowId,
                    "Effective renderer: " + o.effectiveChronicXMode()
                            + ", workers: " + o.effectiveWorkerThreads()
                            + (o.effectiveWorkerThreads() == 0 ? " (auto)" : ""),
                    "What will actually run after the next restart, with safe mode "
                            + "taken into account.",
                    List.of("effective", "renderer", "workers", "safe mode"));
            case "compat_fallback" -> infoMeta(rowId,
                    "ChronicX failure falls back to vanilla per layer",
                    "If part of ChronicX fails, that layer falls back to vanilla "
                            + "rendering instead of crashing.",
                    List.of("fallback", "vanilla", "failure", "crash"));
            case "compat_incompatible" -> infoMeta(rowId,
                    "Standalone Sodium / Iris / Embeddium: remove them",
                    "Loader-level incompatibilities are declared in "
                            + "neoforge.mods.toml and cannot be toggled here.",
                    List.of("incompatible", "sodium", "iris", "embeddium", "shaders"));
            case "compat_override" -> infoMeta(rowId,
                    "Dev override: -Dvexor.chronicx.mode=off|observe|suppress",
                    "A JVM flag that beats both safe mode and the stored renderer mode.",
                    List.of("override", "jvm", "flag", "developer", "mode"));
            case "overlay_enabled" -> meta(rowId, Section.DIAGNOSTICS, Kind.TOGGLE,
                    "FPS overlay", onOff(o.overlay.enabled),
                    "Small on-screen readout of FPS and system use.",
                    List.of("fps", "overlay", "hud", "frame rate"),
                    false, onOff(d.overlay.enabled),
                    o.overlay.enabled == d.overlay.enabled,
                    null, null, null);
            case "overlay_corner" -> meta(rowId, Section.DIAGNOSTICS, Kind.CYCLE,
                    "Overlay corner", cornerLabel(o.overlay.corner),
                    "Which corner of the screen the FPS overlay sits in.",
                    List.of("overlay", "corner", "position", "hud"),
                    false, cornerLabel(d.overlay.corner),
                    o.overlay.corner == d.overlay.corner,
                    null, null, null);
            case "overlay_scale" -> meta(rowId, Section.DIAGNOSTICS, Kind.CYCLE,
                    "Overlay size", o.overlay.scalePercent + "%",
                    "Size of the FPS overlay text.",
                    List.of("overlay", "size", "scale", "hud", "percent"),
                    false, d.overlay.scalePercent + "%",
                    o.overlay.scalePercent == d.overlay.scalePercent,
                    50, 200, 10);
            case "overlay_cpu" -> meta(rowId, Section.DIAGNOSTICS, Kind.TOGGLE,
                    "Overlay CPU", onOff(o.overlay.showCpu),
                    "Shows CPU use in the FPS overlay.",
                    List.of("overlay", "cpu", "hud"),
                    false, onOff(d.overlay.showCpu),
                    o.overlay.showCpu == d.overlay.showCpu,
                    null, null, null);
            case "overlay_memory" -> meta(rowId, Section.DIAGNOSTICS, Kind.TOGGLE,
                    "Overlay memory", onOff(o.overlay.showMemory),
                    "Shows memory use in the FPS overlay.",
                    List.of("overlay", "memory", "ram", "hud"),
                    false, onOff(d.overlay.showMemory),
                    o.overlay.showMemory == d.overlay.showMemory,
                    null, null, null);
            case "diagnostics_verbose" -> meta(rowId, Section.DIAGNOSTICS, Kind.TOGGLE,
                    "Verbose diagnostics (per-cache lines)",
                    onOff(o.diagnostics.verbose),
                    "Adds one diagnostics line per cache instead of a single total.",
                    List.of("diagnostics", "verbose", "cache", "debug"),
                    false, onOff(d.diagnostics.verbose),
                    o.diagnostics.verbose == d.diagnostics.verbose,
                    null, null, null);
            case "diagnostics_refresh" -> new Metadata(rowId, Section.DIAGNOSTICS,
                    Kind.SCREEN, "Refresh diagnostics", "",
                    "Re-reads the diagnostics numbers. Handled by the screen; "
                            + "nothing is stored.",
                    List.of("diagnostics", "refresh", "debug"),
                    false, "", true, null, null, null, false);
            default -> null;
        };
    }

    /**
     * Search match for a settings search box: every whitespace-separated
     * word in {@code query} must appear in the row's name, value, tooltip,
     * section or keywords (case-insensitive). Blank query matches all.
     */
    public static boolean matchesSearch(Metadata m, String query) {
        if (m == null) return false;
        if (query == null || query.isBlank()) return true;
        String haystack = (m.id() + " " + m.section().title + " " + m.name() + " "
                + m.valueLabel() + " " + m.tooltip() + " "
                + String.join(" ", m.searchKeywords())).toLowerCase(Locale.ROOT);
        for (String word : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (!haystack.contains(word)) return false;
        }
        return true;
    }

    /** {@link #matchesSearch(Metadata, String)} for a row directly. */
    public static boolean matchesSearch(Row row, ChronicExtraOptions o, String query) {
        return matchesSearch(metadata(row, o), query);
    }

    /**
     * Reset one stored setting to its default. INFO/SCREEN/unknown rows and
     * rows already at their default change nothing. Caller saves.
     */
    public static Activation resetToDefault(String rowId, ChronicExtraOptions o) {
        Metadata m = metadata(rowId, o);
        if (m == null || !m.resettable() || m.isDefault()) return Activation.NONE;
        ChronicExtraOptions d = ChronicExtraOptions.defaults();
        switch (rowId) {
            case "chronicx_mode" -> o.chronicx.mode = d.chronicx.mode;
            case "workers" -> o.chronicx.workerThreads = d.chronicx.workerThreads;
            case "upload_budget" -> o.chronicx.uploadBudgetMs = d.chronicx.uploadBudgetMs;
            case "snapshot_budget" ->
                    o.chronicx.snapshotBudgetMs = d.chronicx.snapshotBudgetMs;
            case "entity_distance" ->
                    o.performance.entityRenderDistance = d.performance.entityRenderDistance;
            case "spawn_chunks" ->
                    o.performance.disableSpawnChunks = d.performance.disableSpawnChunks;
            case "leaves" -> o.quality.leavesQuality = d.quality.leavesQuality;
            case "vignette" -> o.quality.enableVignette = d.quality.enableVignette;
            case "weather" -> o.extra.weatherRender = d.extra.weatherRender;
            case "hide_toasts" -> o.extra.hideToasts = d.extra.hideToasts;
            case "brain_enabled" -> o.memory.brainEnabled = d.memory.brainEnabled;
            case "brain_observe_only" ->
                    o.memory.brainObserveOnly = d.memory.brainObserveOnly;
            case "brain_aggressiveness" ->
                    o.memory.brainAggressiveness = d.memory.brainAggressiveness;
            case "heap_budget" -> o.memory.heapBudgetMb = d.memory.heapBudgetMb;
            case "derived_cache" -> o.memory.derivedCacheMb = d.memory.derivedCacheMb;
            case "disk_cache" -> o.memory.diskCacheEnabled = d.memory.diskCacheEnabled;
            case "safe_mode" -> o.compatibility.safeMode = d.compatibility.safeMode;
            case "overlay_enabled" -> o.overlay.enabled = d.overlay.enabled;
            case "overlay_corner" -> o.overlay.corner = d.overlay.corner;
            case "overlay_scale" -> o.overlay.scalePercent = d.overlay.scalePercent;
            case "overlay_cpu" -> o.overlay.showCpu = d.overlay.showCpu;
            case "overlay_memory" -> o.overlay.showMemory = d.overlay.showMemory;
            case "diagnostics_verbose" -> o.diagnostics.verbose = d.diagnostics.verbose;
            default -> { return Activation.NONE; }
        }
        return changed(m.requiresRestart());
    }

    /** Reset every resettable row in a section. Caller saves. */
    public static Activation resetSection(Section section, ChronicExtraOptions o) {
        boolean anyChanged = false, anyRestart = false;
        for (Row row : rows(section, o)) {
            Activation a = resetToDefault(row.id(), o);
            anyChanged |= a.changed();
            anyRestart |= a.requiresRestart();
        }
        return new Activation(anyChanged, anyRestart);
    }

    /**
     * Reset every stored ChronicExtra setting to its default, safe mode
     * included. Vanilla SCREEN rows are not touched. Caller saves.
     */
    public static Activation resetAll(ChronicExtraOptions o) {
        boolean anyChanged = false, anyRestart = false;
        for (Section s : Section.values()) {
            Activation a = resetSection(s, o);
            anyChanged |= a.changed();
            anyRestart |= a.requiresRestart();
        }
        return new Activation(anyChanged, anyRestart);
    }

    /**
     * Like {@link #activate} but cycles go one step backwards (right-click /
     * left-arrow behaviour). Toggles flip the same way. Caller saves.
     */
    public static Activation activateReverse(String rowId, ChronicExtraOptions o) {
        switch (rowId) {
            case "chronicx_mode" -> {
                o.chronicx.mode = switch (o.chronicx.mode) {
                    case "suppress" -> "off";
                    case "off" -> "observe";
                    default -> "suppress";
                };
                return changed(true);
            }
            case "workers" -> {
                o.chronicx.workerThreads = (o.chronicx.workerThreads + 4) % 5;
                return changed(true);
            }
            case "upload_budget" -> {
                o.chronicx.uploadBudgetMs =
                        o.chronicx.uploadBudgetMs <= 1 ? 8 : o.chronicx.uploadBudgetMs / 2;
                return changed(true);
            }
            case "snapshot_budget" -> {
                o.chronicx.snapshotBudgetMs =
                        o.chronicx.snapshotBudgetMs <= 1 ? 8 : o.chronicx.snapshotBudgetMs / 2;
                return changed(true);
            }
            case "entity_distance" -> {
                int v = o.performance.entityRenderDistance;
                o.performance.entityRenderDistance = v == 0 ? 128 : Math.max(0, v - 16);
                return changed(false);
            }
            case "leaves" -> {
                ChronicExtraOptions.LeavesQuality[] v =
                        ChronicExtraOptions.LeavesQuality.values();
                o.quality.leavesQuality = v[(o.quality.leavesQuality.ordinal()
                        + v.length - 1) % v.length];
                return changed(false);
            }
            case "brain_aggressiveness" -> {
                o.memory.brainAggressiveness = switch (o.memory.brainAggressiveness) {
                    case "GENTLE" -> "SURVIVAL";
                    case "SURVIVAL" -> "BALANCED";
                    default -> "GENTLE";
                };
                return changed(true);
            }
            case "heap_budget" -> {
                o.memory.heapBudgetMb = switch (o.memory.heapBudgetMb) {
                    case 0 -> 8192;
                    case 8192 -> 6144;
                    case 6144 -> 4096;
                    case 4096 -> 3072;
                    case 3072 -> 2048;
                    case 2048 -> 1024;
                    default -> 0;
                };
                return changed(true);
            }
            case "derived_cache" -> {
                o.memory.derivedCacheMb = switch (o.memory.derivedCacheMb) {
                    case 8 -> 128;
                    case 128 -> 64;
                    case 64 -> 32;
                    case 32 -> 16;
                    default -> 8;
                };
                return changed(true);
            }
            case "overlay_corner" -> {
                ChronicExtraOptions.OverlaySettings.Corner[] v =
                        ChronicExtraOptions.OverlaySettings.Corner.values();
                ChronicExtraOptions.OverlaySettings.Corner cur = o.overlay.corner == null
                        ? ChronicExtraOptions.OverlaySettings.Corner.TOP_RIGHT
                        : o.overlay.corner;
                o.overlay.corner = v[(cur.ordinal() + v.length - 1) % v.length];
                return changed(false);
            }
            case "overlay_scale" -> {
                o.overlay.scalePercent = o.overlay.scalePercent <= 50
                        ? 200 : o.overlay.scalePercent - 10;
                return changed(false);
            }
            case "spawn_chunks", "vignette", "weather", "hide_toasts",
                    "brain_enabled", "brain_observe_only", "disk_cache", "safe_mode",
                    "overlay_enabled", "overlay_cpu", "overlay_memory",
                    "diagnostics_verbose" -> {
                return activate(rowId, o);
            }
            default -> {
                return Activation.NONE;
            }
        }
    }

    private static Metadata meta(String id, Section s, Kind k, String name,
                                 String value, String tooltip, List<String> keywords,
                                 boolean restart, String defaultValue,
                                 boolean isDefault, Integer min, Integer max,
                                 Integer step) {
        return new Metadata(id, s, k, name, value, tooltip, keywords, restart,
                defaultValue, isDefault, min, max, step, true);
    }

    private static Metadata screenMeta(String id, String name, String tooltip,
                                       List<String> keywords) {
        return new Metadata(id, Section.PERFORMANCE, Kind.SCREEN, name, "", tooltip,
                keywords, false, "", true, null, null, null, false);
    }

    private static Metadata infoMeta(String id, String name, String tooltip,
                                     List<String> keywords) {
        return new Metadata(id, Section.COMPATIBILITY, Kind.INFO, name, "", tooltip,
                keywords, false, "", true, null, null, null, false);
    }

    private static String cornerLabel(ChronicExtraOptions.OverlaySettings.Corner c) {
        if (c == null) c = ChronicExtraOptions.OverlaySettings.Corner.TOP_RIGHT;
        return switch (c) {
            case TOP_LEFT -> "Top left";
            case TOP_RIGHT -> "Top right";
            case BOTTOM_LEFT -> "Bottom left";
            case BOTTOM_RIGHT -> "Bottom right";
        };
    }

    private static Row row(String id, Section s, Kind k, boolean restart, String label) {
        return new Row(id, s, k, label, restart);
    }

    private static Activation changed(boolean restart) {
        return new Activation(true, restart);
    }

    private static String onOff(boolean v) { return v ? "ON" : "OFF"; }
}
