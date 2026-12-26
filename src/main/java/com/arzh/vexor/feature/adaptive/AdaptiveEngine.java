package com.arzh.vexor.feature.adaptive;

import com.arzh.vexor.config.VexorConfig;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModInfo;
import org.slf4j.Logger;

/**
 * Wired adaptive engine (client): hardware assessment via Java APIs,
 * installed-modpack analysis via the loader mod list, Balanced / Fastest /
 * Best Video recommendations, confirmation diff, application to VEXOR's
 * own config values only, per-field persistence, and undo (previous
 * values kept in memory and in {@code config/vexor/adaptive-undo.properties}
 * so undo survives a restart).
 *
 * <p>Honest limits: CPU is logical core count only (no per-core speed),
 * memory is max heap plus total system RAM when the OS bean exposes it,
 * VRAM is not detectable portably and is scored as unknown/neutral, and
 * per-mod load is a documented keyword heuristic
 * ({@link AdaptiveLogic#evaluateMod}), not profiling. This is not
 * modpack-wide intelligence: it changes seven VEXOR config fields and
 * nothing else — no vanilla options, no other mod's config, no gameplay
 * or server settings. Nothing is applied without an explicit confirm
 * after seeing the diff.
 */
public final class AdaptiveEngine {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** One completed analysis, shown to the user before anything applies. */
    public record Analysis(int logicalCores, long maxHeapMb, long totalRamMb,
                           int modCount, int weightedModCount,
                           Map<AdaptiveLogic.ModCategory, Integer> categoryCounts,
                           List<AdaptiveLogic.ModEvaluation> heaviest,
                           AdaptiveLogic.Result result,
                           PresetLogic.Preset balancedRecommendation) {
        public List<String> summaryLines() {
            List<String> lines = new ArrayList<>();
            lines.add("Hardware: " + logicalCores + " logical cores, max heap "
                    + maxHeapMb + " MB" + (totalRamMb > 0
                    ? ", system RAM " + totalRamMb + " MB" : ", system RAM unknown")
                    + ", VRAM unknown (scored neutral)");
            lines.add("Modpack: " + modCount + " mods, weighted count "
                    + weightedModCount + " (keyword heuristic, not profiling)");
            StringBuilder cats = new StringBuilder("Categories:");
            categoryCounts.forEach((c, n) -> cats.append(' ').append(c).append('=').append(n));
            lines.add(cats.toString());
            if (!heaviest.isEmpty()) {
                StringBuilder h = new StringBuilder("Heaviest by heuristic:");
                for (AdaptiveLogic.ModEvaluation m : heaviest) {
                    h.append(' ').append(m.displayName())
                            .append('(').append(m.category()).append(')');
                }
                lines.add(h.toString());
            }
            lines.add("Score: capability " + result.capabilityScore()
                    + " - mod load " + result.modLoadPenalty()
                    + " = " + result.effectiveScore() + " (" + result.tier() + ")"
                    + (result.incompleteInputs() ? " [partly estimated]" : ""));
            lines.add("Balanced goal recommends: " + balancedRecommendation.displayName());
            lines.add("Fastest and Best Video apply exactly as named. "
                    + "Nothing changes until you confirm a diff.");
            return lines;
        }
    }

    private static Analysis lastAnalysis;
    private static PresetLogic.Preset stagedPreset;
    private static AdaptiveLogic.ConfigSnapshot undoSnapshot;

    private AdaptiveEngine() {}

    /** Assess hardware + installed mods. Read-only; applies nothing. */
    public static Analysis analyse() {
        int cores = Runtime.getRuntime().availableProcessors();
        long maxHeapMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        long totalRamMb = totalRamMb();
        List<AdaptiveLogic.ModEvaluation> mods = new ArrayList<>();
        try {
            for (IModInfo info : ModList.get().getMods()) {
                mods.add(AdaptiveLogic.evaluateMod(info.getModId(), info.getDisplayName()));
            }
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("VEXOR adaptive: mod list unavailable, scoring without it", e);
        }
        Map<AdaptiveLogic.ModCategory, Integer> counts =
                new EnumMap<>(AdaptiveLogic.ModCategory.class);
        for (AdaptiveLogic.ModEvaluation m : mods) {
            if (m.loadPoints() > 0) counts.merge(m.category(), 1, Integer::sum);
        }
        List<AdaptiveLogic.ModEvaluation> heaviest = mods.stream()
                .filter(m -> m.loadPoints() > 0)
                .sorted(Comparator.comparingInt(AdaptiveLogic.ModEvaluation::loadPoints)
                        .reversed())
                .limit(5)
                .toList();
        int weighted = AdaptiveLogic.weightedModCount(mods);
        // VRAM unknown (0) -> neutral GPU score, flagged incomplete.
        AdaptiveLogic.Result result = AdaptiveLogic.evaluate(cores, maxHeapMb, 0, weighted);
        lastAnalysis = new Analysis(cores, maxHeapMb, totalRamMb, mods.size(), weighted,
                counts, heaviest, result,
                AdaptiveLogic.recommend(PresetLogic.Preset.BALANCED, result));
        return lastAnalysis;
    }

    private static long totalRamMb() {
        try {
            java.lang.management.OperatingSystemMXBean bean =
                    java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof com.sun.management.OperatingSystemMXBean sun) {
                return sun.getTotalMemorySize() / (1024 * 1024);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Unknown RAM is scored from heap alone; never fatal.
        }
        return -1;
    }

    public static Analysis lastAnalysis() {
        return lastAnalysis;
    }

    /** Current VEXOR-owned config values the presets may change. */
    public static AdaptiveLogic.ConfigSnapshot currentSnapshot() {
        return new AdaptiveLogic.ConfigSnapshot(
                VexorConfig.hideBehindWalls, VexorConfig.entityDrawDistance,
                VexorConfig.blockEntityDrawDistance, VexorConfig.hideBacks,
                VexorConfig.showRainAndSnow, VexorConfig.skipEmptyParticles,
                VexorConfig.skipFovEffectWhenOff);
    }

    /**
     * Stage a preset and return its confirmation diff. Applies nothing;
     * {@link #confirm()} is the only path that writes.
     */
    public static List<AdaptiveLogic.Change> stage(PresetLogic.Preset preset) {
        stagedPreset = preset;
        return AdaptiveLogic.diff(currentSnapshot(), AdaptiveLogic.snapshotFor(preset));
    }

    public static PresetLogic.Preset stagedPreset() {
        return stagedPreset;
    }

    /**
     * Apply the staged preset: save undo snapshot first, write changed
     * fields to the live config, persist each changed field individually.
     * @return lines describing what changed, or why nothing did
     */
    public static List<String> confirm() {
        if (stagedPreset == null) {
            return List.of("Nothing staged. Analyse first, then pick Fastest, "
                    + "Balanced or Best Video to see its diff.");
        }
        AdaptiveLogic.ConfigSnapshot before = currentSnapshot();
        AdaptiveLogic.ConfigSnapshot target = AdaptiveLogic.snapshotFor(stagedPreset);
        List<AdaptiveLogic.Change> changes = AdaptiveLogic.diff(before, target);
        String name = stagedPreset.displayName();
        stagedPreset = null;
        if (changes.isEmpty()) {
            return List.of(name + " already matches your current VEXOR settings; "
                    + "nothing changed.");
        }
        undoSnapshot = before;
        saveUndoFile(before);
        applySnapshot(target, changes);
        List<String> lines = new ArrayList<>();
        lines.add("Applied " + name + " (" + changes.size() + " VEXOR setting"
                + (changes.size() == 1 ? "" : "s") + " changed, saved per-field):");
        for (AdaptiveLogic.Change c : changes) lines.add("  " + c.line());
        lines.add("Undo is available (settings Adaptive tab or /vexor adaptive undo).");
        return lines;
    }

    /** Restore the values from before the last apply. */
    public static List<String> undo() {
        AdaptiveLogic.ConfigSnapshot restore = undoSnapshot != null
                ? undoSnapshot : loadUndoFile();
        if (restore == null) {
            return List.of("No adaptive change to undo.");
        }
        List<AdaptiveLogic.Change> changes =
                AdaptiveLogic.diff(currentSnapshot(), restore);
        undoSnapshot = null;
        deleteUndoFile();
        if (changes.isEmpty()) {
            return List.of("Current settings already match the pre-apply values.");
        }
        applySnapshot(restore, changes);
        List<String> lines = new ArrayList<>();
        lines.add("Undid adaptive apply (" + changes.size() + " setting"
                + (changes.size() == 1 ? "" : "s") + " restored, saved per-field):");
        for (AdaptiveLogic.Change c : changes) lines.add("  " + c.line());
        return lines;
    }

    public static boolean hasUndo() {
        return undoSnapshot != null || loadUndoFile() != null;
    }

    private static void applySnapshot(AdaptiveLogic.ConfigSnapshot target,
                                      List<AdaptiveLogic.Change> changes) {
        VexorConfig.hideBehindWalls = target.hideBehindWalls();
        VexorConfig.entityDrawDistance = target.entityDrawDistance();
        VexorConfig.blockEntityDrawDistance = target.blockEntityDrawDistance();
        VexorConfig.hideBacks = target.hideBacks();
        VexorConfig.showRainAndSnow = target.showRainAndSnow();
        VexorConfig.skipEmptyParticles = target.skipEmptyParticles();
        VexorConfig.skipFovEffectWhenOff = target.skipFovEffectWhenOff();
        for (AdaptiveLogic.Change c : changes) {
            VexorConfig.persistField(c.fieldId());
        }
    }

    // ---- undo persistence (config/vexor/adaptive-undo.properties) ----

    private static Path undoFile() {
        return FMLPaths.CONFIGDIR.get().resolve("vexor").resolve("adaptive-undo.properties");
    }

    private static void saveUndoFile(AdaptiveLogic.ConfigSnapshot snapshot) {
        try {
            Path file = undoFile();
            Files.createDirectories(file.getParent());
            Properties p = new Properties();
            snapshot.toMap().forEach(p::setProperty);
            try (Writer w = Files.newBufferedWriter(file)) {
                p.store(w, "VEXOR adaptive undo: values before last apply");
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("VEXOR adaptive: could not save undo file; "
                    + "undo still works this session", e);
        }
    }

    private static AdaptiveLogic.ConfigSnapshot loadUndoFile() {
        try {
            Path file = undoFile();
            if (!Files.isRegularFile(file)) return null;
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            }
            Map<String, String> map = new HashMap<>();
            for (String key : p.stringPropertyNames()) map.put(key, p.getProperty(key));
            return AdaptiveLogic.ConfigSnapshot.fromMap(map);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void deleteUndoFile() {
        try {
            Files.deleteIfExists(undoFile());
        } catch (IOException | RuntimeException ignored) {
            // A stale undo file only offers an undo that then no-ops.
        }
    }
}
