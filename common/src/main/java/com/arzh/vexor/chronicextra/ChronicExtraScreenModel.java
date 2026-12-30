package com.arzh.vexor.chronicextra;

import java.util.List;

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

    private static Row row(String id, Section s, Kind k, boolean restart, String label) {
        return new Row(id, s, k, label, restart);
    }

    private static Activation changed(boolean restart) {
        return new Activation(true, restart);
    }

    private static String onOff(boolean v) { return v ? "ON" : "OFF"; }
}
