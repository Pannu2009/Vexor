package com.arzh.vexor.feature.adaptive;

import com.arzh.vexor.config.VexorConfig;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import com.arzh.vexor.feature.adaptive.mods.ModInfo;
import com.arzh.vexor.feature.adaptive.mods.ModpackScanner;
import com.arzh.vexor.feature.adaptive.mods.ModRating;
import com.arzh.vexor.feature.adaptive.mods.ScanReport;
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
 * <p>Gate: this engine is the {@code adaptive} module. When safe mode, the
 * early kill list, or a compat gate disables it
 * ({@link VexorConfig#moduleAllowed}), analyse is read-only and labelled
 * as such, and stage / confirm / undo refuse in the engine itself, so the
 * settings tab and the client command inherit the gate. A disabled module
 * never mutates or persists config.
 *
 * <p>Balanced is the adaptive goal: staging Balanced applies the analysis
 * recommendation (Fastest / Balanced / Best Video values), and the diff
 * says which. Fastest and Best Video apply exactly as named.
 *
 * <p>Exactness: a staged diff binds the before-snapshot, target, changed
 * fields and staging time. Confirm applies exactly that diff, only while
 * current settings still equal the staged before-snapshot and within
 * {@link AdaptiveLogic#STAGED_TTL_MS}; otherwise it refuses and asks for a
 * fresh stage. Re-analysis and screen close cancel staging. Undo restores
 * only fields the apply actually changed, and skips any of those fields
 * changed manually since the apply instead of clobbering them.
 *
 * <p>Honest limits: CPU is logical core count only (no per-core speed),
 * memory is max heap plus total system RAM when the OS bean exposes it,
 * VRAM is not detectable portably and is scored as unknown/neutral, and
 * per-mod load is a documented keyword heuristic
 * ({@link AdaptiveLogic#evaluateMod}), not profiling. This is not
 * modpack-wide intelligence: it changes seven VEXOR config fields and
 * nothing else — no vanilla options, no other mod's config, no gameplay
 * or server settings. Nothing is applied without an explicit confirm
 * after seeing the diff. Persistence failures are reported as live-only
 * with the write queued for retry, never as "saved".
 */
public final class AdaptiveEngine {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MODULE_ID = "adaptive";

    /** One completed analysis, shown to the user before anything applies. */
    public record Analysis(int logicalCores, long maxHeapMb, long totalRamMb,
                           int modCount, int weightedModCount,
                           Map<AdaptiveLogic.ModCategory, Integer> categoryCounts,
                           List<AdaptiveLogic.ModEvaluation> heaviest,
                           AdaptiveLogic.Result result,
                           PresetLogic.Preset balancedRecommendation,
                           String gateReason,
                           ScanReport scanReport) {
        public List<String> summaryLines() {
            List<String> lines = new ArrayList<>();
            if (gateReason != null && !gateReason.isEmpty()) {
                lines.add("Adaptive is DISABLED (" + gateReason + "): analysis is "
                        + "read-only; staging, applying and undo are blocked "
                        + "until the gate lifts.");
            }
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
            if (scanReport != null && scanReport.totalMods() > 0) {
                lines.add("Modpack scan (section 17): grade " + scanReport.grade()
                        + ", aggregate score " + scanReport.aggregateScore()
                        + "/100, " + scanReport.heavyMods().size()
                        + " heavy mods (heuristic rating, not profiling; "
                        + "dependency data not read, advice capped by category)");
                StringBuilder top = new StringBuilder("Top rated:");
                scanReport.ratings().stream().limit(5).forEach(r -> top
                        .append(' ').append(r.mod().name())
                        .append('(').append(r.score()).append(',')
                        .append(r.advice()).append(')'));
                lines.add(top.toString());
                for (String warning : scanReport.warnings()) {
                    lines.add("Scan warning: " + warning);
                }
            }
            lines.add("Score: capability " + result.capabilityScore()
                    + " - mod load " + result.modLoadPenalty()
                    + " = " + result.effectiveScore() + " (" + result.tier() + ")"
                    + (result.incompleteInputs() ? " [partly estimated]" : ""));
            lines.add("Balanced goal recommends: " + balancedRecommendation.displayName()
                    + " — pressing Balanced applies the "
                    + balancedRecommendation.displayName() + " values.");
            lines.add("Fastest and Best Video apply exactly as named. "
                    + "Nothing changes until you confirm a diff.");
            return lines;
        }
    }

    /** Result of staging: exact diff + display lines; nothing applied yet. */
    public record StageOutcome(boolean staged, PresetLogic.Preset requested,
                               PresetLogic.Preset effective,
                               List<AdaptiveLogic.Change> diff, List<String> lines) {}

    /** A staged diff, bound to its before-snapshot and staging time. */
    private record Staged(PresetLogic.Preset requested, PresetLogic.Preset effective,
                          AdaptiveLogic.ConfigSnapshot before,
                          AdaptiveLogic.ConfigSnapshot target,
                          List<AdaptiveLogic.Change> diff, long stagedAtMs) {}

    /** Undo record: pre-apply values + exactly which fields were applied. */
    private record UndoRecord(AdaptiveLogic.ConfigSnapshot before,
                              AdaptiveLogic.ConfigSnapshot appliedTarget,
                              List<String> appliedFieldIds) {}

    private static Analysis lastAnalysis;
    private static Staged staged;
    private static UndoRecord undoRecord;

    private AdaptiveEngine() {}

    public static boolean adaptiveAllowed() {
        return VexorConfig.moduleAllowed(MODULE_ID);
    }

    private static String blockedLine(String action) {
        return "Adaptive is DISABLED (" + VexorConfig.moduleGateReason(MODULE_ID)
                + "); " + action + " blocked. No setting was changed or saved.";
    }

    /** Assess hardware + installed mods. Read-only; cancels any staging. */
    public static Analysis analyse() {
        staged = null; // re-analysis expires a staged diff
        int cores = Runtime.getRuntime().availableProcessors();
        long maxHeapMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        long totalRamMb = totalRamMb();
        List<AdaptiveLogic.ModEvaluation> mods = new ArrayList<>();
        List<ModInfo> scanInput = new ArrayList<>();
        try {
            for (IModInfo info : ModList.get().getMods()) {
                AdaptiveLogic.ModEvaluation evaluation =
                        AdaptiveLogic.evaluateMod(info.getModId(), info.getDisplayName());
                mods.add(evaluation);
                scanInput.add(new ModInfo(info.getModId(), info.getDisplayName(),
                        "", "", 0, scanCategory(evaluation.category()),
                        java.util.Set.of(), java.util.Set.of(), null));
            }
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("VEXOR adaptive: mod list unavailable, scoring without it", e);
        }
        ScanReport scanReport;
        try {
            scanReport = new ModpackScanner().scan(scanInput);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("VEXOR adaptive: modpack scan failed, continuing without it", e);
            scanReport = ScanReport.empty();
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
        AdaptiveLogic.Result result = AdaptiveLogic.evaluate(cores, maxHeapMb, 0, weighted);
        lastAnalysis = new Analysis(cores, maxHeapMb, totalRamMb, mods.size(), weighted,
                counts, heaviest, result,
                AdaptiveLogic.recommend(PresetLogic.Preset.BALANCED, result),
                VexorConfig.moduleGateReason(MODULE_ID),
                scanReport);
        return lastAnalysis;
    }

    /** Map the existing keyword category onto section 17's category set. */
    private static com.arzh.vexor.feature.adaptive.mods.ModCategory scanCategory(
            AdaptiveLogic.ModCategory category) {
        return switch (category) {
            case RENDERER -> com.arzh.vexor.feature.adaptive.mods.ModCategory.RENDERING;
            case WORLDGEN -> com.arzh.vexor.feature.adaptive.mods.ModCategory.WORLDGEN;
            case ENTITY -> com.arzh.vexor.feature.adaptive.mods.ModCategory.ENTITY;
            case CONTENT -> com.arzh.vexor.feature.adaptive.mods.ModCategory.CONTENT;
            case LIBRARY -> com.arzh.vexor.feature.adaptive.mods.ModCategory.LIBRARY;
            case UNKNOWN -> com.arzh.vexor.feature.adaptive.mods.ModCategory.UNKNOWN;
        };
    }

    private static long totalRamMb() {
        try {
            java.lang.management.OperatingSystemMXBean bean =
                    java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof com.sun.management.OperatingSystemMXBean sun) {
                return sun.getTotalMemorySize() / (1024 * 1024);
            }
        } catch (RuntimeException | LinkageError ignored) {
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
     * Stage a preset and return its exact confirmation diff. Applies
     * nothing; {@link #confirm()} is the only path that writes, and only
     * for this staged diff while it is fresh and settings are unchanged.
     * Balanced resolves to the analysis recommendation.
     */
    public static StageOutcome stage(PresetLogic.Preset preset) {
        PresetLogic.Preset requested = preset == null
                ? PresetLogic.Preset.BALANCED : preset;
        if (!adaptiveAllowed()) {
            staged = null;
            return new StageOutcome(false, requested, requested, List.of(),
                    List.of(blockedLine("staging")));
        }
        if (lastAnalysis == null) analyse();
        PresetLogic.Preset effective = AdaptiveLogic.resolveEffectivePreset(
                requested, lastAnalysis.balancedRecommendation());
        AdaptiveLogic.ConfigSnapshot before = currentSnapshot();
        AdaptiveLogic.ConfigSnapshot target = AdaptiveLogic.snapshotFor(effective);
        List<AdaptiveLogic.Change> diff = AdaptiveLogic.diff(before, target);
        staged = new Staged(requested, effective, before, target, diff,
                System.currentTimeMillis());
        List<String> lines = new ArrayList<>();
        String name = displayName(requested, effective);
        if (diff.isEmpty()) {
            lines.add(name + " already matches your current VEXOR settings.");
            lines.add("Nothing to apply.");
        } else {
            lines.add(name + " would change:");
            for (AdaptiveLogic.Change c : diff) lines.add("  " + c.line());
            lines.add("Confirm within " + (AdaptiveLogic.STAGED_TTL_MS / 1000)
                    + "s to apply exactly this diff. Nothing has changed yet.");
        }
        return new StageOutcome(true, requested, effective, diff, List.copyOf(lines));
    }

    private static String displayName(PresetLogic.Preset requested,
                                      PresetLogic.Preset effective) {
        if (requested == PresetLogic.Preset.BALANCED && effective != requested) {
            return "Balanced (adaptive: " + effective.displayName() + " values)";
        }
        return effective.displayName();
    }

    /** The staged effective preset, or null if none / expired / gated. */
    public static PresetLogic.Preset stagedPreset() {
        if (staged == null) return null;
        if (!adaptiveAllowed()
                || AdaptiveLogic.stagedExpired(staged.stagedAtMs(),
                        System.currentTimeMillis())) {
            staged = null;
            return null;
        }
        return staged.effective();
    }

    /** Cancel any staged diff (settings screen close, tab switch). */
    public static void cancelStaged() {
        staged = null;
    }

    /**
     * Apply exactly the staged diff: refuses when gated, expired, or when
     * current settings no longer equal the staged before-snapshot (a
     * manual change since staging is never overwritten unseen).
     */
    public static List<String> confirm() {
        if (!adaptiveAllowed()) {
            staged = null;
            return List.of(blockedLine("confirm"));
        }
        if (staged == null) {
            return List.of("Nothing staged. Analyse first, then pick Fastest, "
                    + "Balanced or Best Video to see its diff.");
        }
        Staged plan = staged;
        staged = null;
        if (AdaptiveLogic.stagedExpired(plan.stagedAtMs(), System.currentTimeMillis())) {
            return List.of("Staged diff expired (older than "
                    + (AdaptiveLogic.STAGED_TTL_MS / 1000)
                    + "s). Nothing was applied; stage again to see a fresh diff.");
        }
        if (!currentSnapshot().equals(plan.before())) {
            return List.of("Settings changed since that diff was staged, so it "
                    + "was NOT applied. Stage again to see the exact new diff.");
        }
        String name = displayName(plan.requested(), plan.effective());
        if (plan.diff().isEmpty()) {
            return List.of(name + " already matches your current VEXOR settings; "
                    + "nothing changed.");
        }
        List<String> appliedIds = plan.diff().stream()
                .map(AdaptiveLogic.Change::fieldId).toList();
        undoRecord = new UndoRecord(plan.before(), plan.target(), appliedIds);
        boolean undoFileSaved = saveUndoFile(undoRecord);
        List<String> failed = applyFields(plan.target(), appliedIds);
        List<String> lines = new ArrayList<>();
        lines.add("Applied " + name + " (" + plan.diff().size() + " VEXOR setting"
                + (plan.diff().size() == 1 ? "" : "s") + " changed"
                + persistSuffix(failed) + "):");
        for (AdaptiveLogic.Change c : plan.diff()) lines.add("  " + c.line());
        lines.add(undoFileSaved
                ? "Undo is available (settings Adaptive tab or /vexor adaptive undo)."
                : "Undo is available this session only (undo file could not be saved).");
        return lines;
    }

    /**
     * Restore pre-apply values for exactly the fields the apply changed.
     * Fields changed manually since the apply are skipped and reported,
     * never clobbered. Refuses while gated; the undo record is kept.
     */
    public static List<String> undo() {
        if (!adaptiveAllowed()) {
            return List.of(blockedLine("undo"));
        }
        UndoRecord record = undoRecord != null ? undoRecord : loadUndoFile();
        if (record == null) {
            return List.of("No adaptive change to undo.");
        }
        AdaptiveLogic.ConfigSnapshot current = currentSnapshot();
        AdaptiveLogic.UndoPlan plan = AdaptiveLogic.undoPlan(
                record.appliedFieldIds(), record.appliedTarget(), current);
        List<AdaptiveLogic.Change> changes = AdaptiveLogic.diff(
                current, restoreSnapshot(current, record.before(), plan.restoreFieldIds()))
                .stream()
                .filter(c -> plan.restoreFieldIds().contains(c.fieldId()))
                .toList();
        List<String> lines = new ArrayList<>();
        boolean keepUndo = false;
        if (changes.isEmpty()) {
            // R3-05: nothing restored (all skipped/manual) — keep the
            // undo record instead of consuming it for no effect.
            keepUndo = !plan.skippedFieldIds().isEmpty();
            lines.add(plan.skippedFieldIds().isEmpty()
                    ? "Current settings already match the pre-apply values."
                    : "Nothing restored: every applied field was changed manually "
                            + "since the apply, so undo left them alone.");
        } else {
            List<String> failed = applyFields(record.before(),
                    changes.stream().map(AdaptiveLogic.Change::fieldId).toList());
            // R3-05: persist failure = undo not durably landed; keep
            // the record so a restart cannot resurrect applied values
            // with no undo left.
            keepUndo = !failed.isEmpty();
            lines.add("Undid adaptive apply (" + changes.size() + " setting"
                    + (changes.size() == 1 ? "" : "s") + " restored"
                    + persistSuffix(failed) + "):");
            for (AdaptiveLogic.Change c : changes) lines.add("  " + c.line());
        }
        if (!plan.skippedFieldIds().isEmpty()) {
            lines.add("Left alone (changed manually since apply): "
                    + String.join(", ", plan.skippedFieldIds()));
        }
        if (keepUndo) {
            undoRecord = record;
            lines.add("Undo record kept (not fully saved / fields skipped); "
                    + "undo again after saving works or fields match.");
        } else {
            undoRecord = null;
            deleteUndoFile();
        }
        return lines;
    }

    private static AdaptiveLogic.ConfigSnapshot restoreSnapshot(
            AdaptiveLogic.ConfigSnapshot current, AdaptiveLogic.ConfigSnapshot before,
            List<String> fieldIds) {
        AdaptiveLogic.ConfigSnapshot out = current;
        for (String fieldId : fieldIds) out = out.withFieldFrom(fieldId, before);
        return out;
    }

    public static boolean hasUndo() {
        return undoRecord != null || loadUndoFile() != null;
    }

    private static String persistSuffix(List<String> failedFieldIds) {
        if (failedFieldIds.isEmpty()) return ", saved per-field";
        return ", live only — file save FAILED for "
                + String.join(", ", failedFieldIds)
                + " (queued for retry, not saved yet)";
    }

    /**
     * Write exactly {@code fieldIds} from {@code target} into the live
     * snapshot and persist each one.
     * @return field ids whose file write failed (live-only, retry queued)
     */
    private static List<String> applyFields(AdaptiveLogic.ConfigSnapshot target,
                                            List<String> fieldIds) {
        List<String> failed = new ArrayList<>();
        for (String fieldId : fieldIds) {
            switch (fieldId) {
                case "hide_behind_walls" -> VexorConfig.hideBehindWalls = target.hideBehindWalls();
                case "entity_draw_distance" ->
                        VexorConfig.entityDrawDistance = target.entityDrawDistance();
                case "block_entity_draw_distance" ->
                        VexorConfig.blockEntityDrawDistance = target.blockEntityDrawDistance();
                case "hide_backs" -> VexorConfig.hideBacks = target.hideBacks();
                case "show_rain_and_snow" -> VexorConfig.showRainAndSnow = target.showRainAndSnow();
                case "skip_empty_particles" ->
                        VexorConfig.skipEmptyParticles = target.skipEmptyParticles();
                case "skip_fov_effect_when_off" ->
                        VexorConfig.skipFovEffectWhenOff = target.skipFovEffectWhenOff();
                default -> { continue; }
            }
            if (!VexorConfig.persistField(fieldId)) failed.add(fieldId);
        }
        return failed;
    }

    // ---- undo persistence (config/vexor/adaptive-undo.properties) ----

    private static Path undoFile() {
        return FMLPaths.CONFIGDIR.get().resolve("vexor").resolve("adaptive-undo.properties");
    }

    /** @return true only if the undo file was written (temp file + rename) */
    private static boolean saveUndoFile(UndoRecord record) {
        try {
            Path file = undoFile();
            Files.createDirectories(file.getParent());
            Properties p = new Properties();
            record.before().toMap().forEach(p::setProperty);
            record.appliedTarget().toMap().forEach(
                    (k, v) -> p.setProperty("applied." + k, v));
            p.setProperty("applied_fields", String.join(",", record.appliedFieldIds()));
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp)) {
                p.store(w, "VEXOR adaptive undo: values before last apply");
            }
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException atomicFailed) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("VEXOR adaptive: could not save undo file; "
                    + "undo still works this session", e);
            return false;
        }
    }

    private static UndoRecord loadUndoFile() {
        try {
            Path file = undoFile();
            if (!Files.isRegularFile(file)) return null;
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            }
            Map<String, String> beforeMap = new HashMap<>();
            Map<String, String> appliedMap = new HashMap<>();
            for (String key : p.stringPropertyNames()) {
                if (key.startsWith("applied.")) {
                    appliedMap.put(key.substring("applied.".length()), p.getProperty(key));
                } else if (!key.equals("applied_fields")) {
                    beforeMap.put(key, p.getProperty(key));
                }
            }
            AdaptiveLogic.ConfigSnapshot before =
                    AdaptiveLogic.ConfigSnapshot.fromMap(beforeMap);
            if (before == null) return null;
            AdaptiveLogic.ConfigSnapshot applied =
                    AdaptiveLogic.ConfigSnapshot.fromMap(appliedMap);
            String fields = p.getProperty("applied_fields", "");
            List<String> appliedIds = new ArrayList<>();
            for (String f : fields.split(",")) {
                String id = f.trim();
                if (!id.isEmpty() && before.valueOf(id) != null) appliedIds.add(id);
            }
            if (applied == null || appliedIds.isEmpty()) {
                // Legacy/corrupt undo file without applied-field data:
                // refuse rather than restore all seven fields blindly.
                return null;
            }
            return new UndoRecord(before, applied, List.copyOf(appliedIds));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void deleteUndoFile() {
        try {
            Files.deleteIfExists(undoFile());
        } catch (IOException | RuntimeException ignored) {
        }
    }
}
