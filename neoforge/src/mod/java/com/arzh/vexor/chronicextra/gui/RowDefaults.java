package com.arzh.vexor.chronicextra.gui;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Section;
import java.util.Objects;

/**
 * Per-row reset-to-default for the settings screen, kept in the gui
 * package because {@link ChronicExtraScreenModel} exposes no default or
 * reset API. Defaults come from {@link ChronicExtraOptions#defaults()},
 * so a reset restores exactly the shipped default for that one field and
 * touches nothing else. Rows with no mapping here (vanilla options, info
 * lines, refresh, or future model rows) simply get no reset button.
 */
final class RowDefaults {
    private RowDefaults() {}

    static boolean resettable(String rowId) {
        return switch (rowId) {
            case "chronicx_mode", "workers", "upload_budget", "snapshot_budget",
                 "entity_distance", "spawn_chunks", "leaves", "vignette",
                 "weather", "hide_toasts", "brain_enabled", "brain_observe_only",
                 "brain_aggressiveness", "heap_budget", "derived_cache",
                 "disk_cache", "safe_mode", "overlay_enabled", "overlay_corner",
                 "overlay_scale", "overlay_cpu",
                 "overlay_memory", "diagnostics_verbose" -> true;
            default -> false;
        };
    }

    static boolean isModified(String rowId, ChronicExtraOptions o) {
        ChronicExtraOptions d = ChronicExtraOptions.defaults();
        return switch (rowId) {
            case "chronicx_mode" -> !Objects.equals(o.chronicx.mode, d.chronicx.mode);
            case "workers" -> o.chronicx.workerThreads != d.chronicx.workerThreads;
            case "upload_budget" -> o.chronicx.uploadBudgetMs != d.chronicx.uploadBudgetMs;
            case "snapshot_budget" -> o.chronicx.snapshotBudgetMs != d.chronicx.snapshotBudgetMs;
            case "entity_distance" ->
                    o.performance.entityRenderDistance != d.performance.entityRenderDistance;
            case "spawn_chunks" ->
                    o.performance.disableSpawnChunks != d.performance.disableSpawnChunks;
            case "leaves" -> o.quality.leavesQuality != d.quality.leavesQuality;
            case "vignette" -> o.quality.enableVignette != d.quality.enableVignette;
            case "weather" -> o.extra.weatherRender != d.extra.weatherRender;
            case "hide_toasts" -> o.extra.hideToasts != d.extra.hideToasts;
            case "brain_enabled" -> o.memory.brainEnabled != d.memory.brainEnabled;
            case "brain_observe_only" ->
                    o.memory.brainObserveOnly != d.memory.brainObserveOnly;
            case "brain_aggressiveness" ->
                    !Objects.equals(o.memory.brainAggressiveness, d.memory.brainAggressiveness);
            case "heap_budget" -> o.memory.heapBudgetMb != d.memory.heapBudgetMb;
            case "derived_cache" -> o.memory.derivedCacheMb != d.memory.derivedCacheMb;
            case "disk_cache" -> o.memory.diskCacheEnabled != d.memory.diskCacheEnabled;
            case "safe_mode" -> o.compatibility.safeMode != d.compatibility.safeMode;
            case "overlay_enabled" -> o.overlay.enabled != d.overlay.enabled;
            case "overlay_corner" -> o.overlay.corner != d.overlay.corner;
            case "overlay_scale" -> o.overlay.scalePercent != d.overlay.scalePercent;
            case "overlay_cpu" -> o.overlay.showCpu != d.overlay.showCpu;
            case "overlay_memory" -> o.overlay.showMemory != d.overlay.showMemory;
            case "diagnostics_verbose" -> o.diagnostics.verbose != d.diagnostics.verbose;
            default -> false;
        };
    }

    /** Restore one field to its default. Returns true if it changed. */
    static boolean reset(String rowId, ChronicExtraOptions o) {
        if (!isModified(rowId, o)) return false;
        ChronicExtraOptions d = ChronicExtraOptions.defaults();
        switch (rowId) {
            case "chronicx_mode" -> o.chronicx.mode = d.chronicx.mode;
            case "workers" -> o.chronicx.workerThreads = d.chronicx.workerThreads;
            case "upload_budget" -> o.chronicx.uploadBudgetMs = d.chronicx.uploadBudgetMs;
            case "snapshot_budget" -> o.chronicx.snapshotBudgetMs = d.chronicx.snapshotBudgetMs;
            case "entity_distance" ->
                    o.performance.entityRenderDistance = d.performance.entityRenderDistance;
            case "spawn_chunks" ->
                    o.performance.disableSpawnChunks = d.performance.disableSpawnChunks;
            case "leaves" -> o.quality.leavesQuality = d.quality.leavesQuality;
            case "vignette" -> o.quality.enableVignette = d.quality.enableVignette;
            case "weather" -> o.extra.weatherRender = d.extra.weatherRender;
            case "hide_toasts" -> o.extra.hideToasts = d.extra.hideToasts;
            case "brain_enabled" -> o.memory.brainEnabled = d.memory.brainEnabled;
            case "brain_observe_only" -> o.memory.brainObserveOnly = d.memory.brainObserveOnly;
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
            default -> { return false; }
        }
        return true;
    }

    static boolean sectionModified(Section section, ChronicExtraOptions o) {
        for (ChronicExtraScreenModel.Row row : ChronicExtraScreenModel.rows(section, o)) {
            if (isModified(row.id(), o)) return true;
        }
        return false;
    }

    /** Reset every mapped row in a section. Returns true if any changed. */
    static boolean resetSection(Section section, ChronicExtraOptions o) {
        boolean changed = false;
        for (ChronicExtraScreenModel.Row row : ChronicExtraScreenModel.rows(section, o)) {
            changed |= reset(row.id(), o);
        }
        return changed;
    }
}
