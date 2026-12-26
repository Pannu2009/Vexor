package com.arzh.vexor.config;

import com.mojang.logging.LogUtils;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;

/**
 * Two-layer config: NeoForge CLIENT/COMMON specs with plain-words keys, plus a
 * volatile snapshot the render path reads without touching config internals.
 * Snapshot defaults mirror spec defaults, so reading before a config loads is
 * safe. Early-config gates (safe mode / killed modules) always win.
 */
public final class VexorConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec COMMON_SPEC;

    private static final ModConfigSpec.BooleanValue VERBOSE_LOGGING;
    private static final ModConfigSpec.BooleanValue HIDE_BEHIND_WALLS;
    private static final ModConfigSpec.IntValue ENTITY_DRAW_DISTANCE;
    private static final ModConfigSpec.IntValue BLOCK_ENTITY_DRAW_DISTANCE;
    private static final ModConfigSpec.ConfigValue<String> DISTANCE_WHITELIST;
    private static final ModConfigSpec.BooleanValue HIDE_BACKS;
    private static final ModConfigSpec.BooleanValue SKIP_EMPTY_PARTICLES;
    private static final ModConfigSpec.BooleanValue SKIP_TUTORIAL;
    private static final ModConfigSpec.BooleanValue SKIP_FOV_EFFECT_WHEN_OFF;
    private static final ModConfigSpec.BooleanValue HIDE_POPUPS;
    private static final ModConfigSpec.BooleanValue SHOW_RAIN_AND_SNOW;
    private static final ModConfigSpec.IntValue PARTICLE_CAP_PER_50MS;
    private static final ModConfigSpec.BooleanValue IMMERSIVE_RENDER_SCALING;
    private static final ModConfigSpec.BooleanValue RENDERER_SCHEDULER;
    private static final ModConfigSpec.IntValue RENDERER_REBUILD_BUDGET;
    private static final ModConfigSpec.BooleanValue RENDERER_NEIGHBOUR_DIRTY;
    private static final ModConfigSpec.BooleanValue MERGE_XP_ORBS;
    private static final ModConfigSpec.DoubleValue XP_MERGE_RADIUS;
    private static final ModConfigSpec.IntValue XP_MAX_VALUE;

    static {
        ModConfigSpec.Builder client = new ModConfigSpec.Builder();
        VERBOSE_LOGGING = client.comment("Verbose VEXOR boot logging")
                .define("verbose_logging", false);
        client.push("culling");
        HIDE_BEHIND_WALLS = client
                .comment("Hide mobs that are fully behind solid walls (render only, they still exist and tick)")
                .define("hide_entities_behind_walls", true);
        ENTITY_DRAW_DISTANCE = client
                .comment("Do not draw mobs farther than this many blocks (0 = no limit). Players, bosses and named mobs always draw.")
                .defineInRange("entity_draw_distance_blocks", 80, 0, 512);
        BLOCK_ENTITY_DRAW_DISTANCE = client
                .comment("Do not draw block entities (chests, signs, banners...) farther than this many blocks (0 = no limit)")
                .defineInRange("block_entity_draw_distance_blocks", 80, 0, 512);
        DISTANCE_WHITELIST = client
                .comment("Comma-separated ids that always draw regardless of distance, e.g. minecraft:villager,minecraft:chest")
                .define("distance_culling_whitelist", "");
        HIDE_BACKS = client
                .comment("Do not draw paintings and item frames when you are behind them")
                .define("hide_backs_of_paintings_and_item_frames", true);
        client.pop();
        client.push("small_skips");
        SKIP_EMPTY_PARTICLES = client.comment("Skip spawning empty (null) particles")
                .define("skip_empty_particles", true);
        SKIP_TUTORIAL = client.comment("Skip the new-player tutorial popups")
                .define("skip_tutorial", false);
        SKIP_FOV_EFFECT_WHEN_OFF = client
                .comment("Skip the field-of-view effect calculation when the FOV effect setting is already off")
                .define("skip_fov_effect_when_off", true);
        client.pop();
        client.push("visual_toggles");
        HIDE_POPUPS = client.comment("Hide popup toasts (advancements, recipes...)")
                .define("hide_popups", false);
        SHOW_RAIN_AND_SNOW = client.comment("Show rain and snow (visual only; weather still happens)")
                .define("show_rain_and_snow", true);
        PARTICLE_CAP_PER_50MS = client.comment("Max new particles per 50ms (0 = no limit). Visual only.")
                .defineInRange("particle_cap_per_50ms", 0, 0, 100000);
        client.pop();
        client.push("immersive");
        IMMERSIVE_RENDER_SCALING = client
                .comment("OPT-IN, default off: far passive animals are drawn on fewer frames (render only; they still tick normally). Never set by adaptive presets.")
                .define("immersive_render_scaling", false);
        client.pop();
        client.push("renderer");
        RENDERER_SCHEDULER = client.comment("VEXOR rebuild scheduler: holds dirty chunk sections and re-issues them to vanilla in priority order within a per-render-frame budget (vanilla still meshes; disabling flushes every held section back to vanilla). Renderer culling/batching are not implemented.")
                .define("renderer_scheduler", true);
        RENDERER_REBUILD_BUDGET = client.comment("Max held dirty sections re-issued to vanilla per render frame (adaptive: fewer when render frames are slow; client ticks never count)")
                .defineInRange("renderer_rebuild_budget_per_frame", 16, 1, 256);
        RENDERER_NEIGHBOUR_DIRTY = client.comment("Also hold the 6 neighbouring sections dirty per section change (default off: vanilla block-dirty already expands to neighbours; on = up to 7x held sections)")
                .define("renderer_neighbour_dirty", false);
        client.pop();
        CLIENT_SPEC = client.build();

        ModConfigSpec.Builder common = new ModConfigSpec.Builder();
        common.push("xp_orbs");
        MERGE_XP_ORBS = common
                .comment("Merge nearby experience orbs on the server into fewer, bigger orbs. Total XP is preserved exactly.")
                .define("merge_xp_orbs", true);
        XP_MERGE_RADIUS = common.comment("How close orbs must be to merge, in blocks")
                .defineInRange("xp_orb_merge_radius_blocks", 2.0, 0.5, 8.0);
        XP_MAX_VALUE = common.comment("Biggest single orb value merging may create")
                .defineInRange("xp_orb_max_value", 1000, 1, 32767);
        common.pop();
        COMMON_SPEC = common.build();
    }

    // ---- volatile snapshot (defaults = spec defaults) ----
    public static volatile boolean verboseLogging;
    public static volatile boolean hideBehindWalls = true;
    public static volatile int entityDrawDistance = 80;
    public static volatile int blockEntityDrawDistance = 80;
    public static volatile Set<String> distanceWhitelist = Set.of();
    public static volatile boolean hideBacks = true;
    public static volatile boolean skipEmptyParticles = true;
    public static volatile boolean skipTutorial;
    public static volatile boolean skipFovEffectWhenOff = true;
    public static volatile boolean hidePopups;
    public static volatile int particleCapPer50ms;
    public static volatile boolean immersiveRenderScaling;
    public static volatile boolean rendererScheduler = true;
    public static volatile int rendererRebuildBudget = 16;
    public static volatile boolean rendererNeighbourDirty = false;
    public static volatile boolean showRainAndSnow = true;
    public static volatile boolean mergeXpOrbs = true;
    public static volatile double xpMergeRadius = 2.0;
    public static volatile int xpMaxValue = 1000;

    private static volatile boolean safeMode;
    private static volatile Set<String> killedModules = Set.of();
    private static volatile Set<String> compatGatedModules = Set.of();
    /** Parsed whitelist for allocation-free hot-path lookup (no id.toString()). */
    public static volatile Set<net.minecraft.resources.ResourceLocation> distanceWhitelistIds = Set.of();

    private VexorConfig() {}

    public static void setGates(boolean safe, Set<String> killed) {
        safeMode = safe;
        killedModules = killed == null ? Set.of() : Set.copyOf(killed);
    }

    /** Set whitelist snapshot + parsed ids together (settings screen). */
    public static void setDistanceWhitelist(Set<String> ids) {
        distanceWhitelist = ids == null ? Set.of() : Set.copyOf(ids);
        java.util.HashSet<net.minecraft.resources.ResourceLocation> parsed = new java.util.HashSet<>();
        for (String id : distanceWhitelist) {
            net.minecraft.resources.ResourceLocation rl =
                    net.minecraft.resources.ResourceLocation.tryParse(id);
            if (rl != null) parsed.add(rl);
        }
        distanceWhitelistIds = Set.copyOf(parsed);
    }

    /** Compat overlap gates (see CompatLogic): gated VEXOR modules stay off. */
    public static void setCompatGates(Set<String> gatedModules) {
        compatGatedModules = gatedModules == null ? Set.of() : Set.copyOf(gatedModules);
    }

    public static Set<String> compatGatedModules() {
        return compatGatedModules;
    }

    /** Feature gate: safe mode, early kill and compat overlap beat config. */
    public static boolean moduleAllowed(String moduleId) {
        return !safeMode && !killedModules.contains(moduleId)
                && !compatGatedModules.contains(moduleId);
    }

    /** Why a module is gated, in plain words; empty when it is allowed. */
    public static String moduleGateReason(String moduleId) {
        if (safeMode) return "safe mode";
        if (killedModules.contains(moduleId)) return "killed by early config";
        if (compatGatedModules.contains(moduleId)) return "compat overlap gate";
        return "";
    }

    /**
     * Fields whose live snapshot value could not be written to TOML yet
     * (spec not loaded, set threw, read-back mismatch). They stay queued
     * here and are retried by {@link #retryPendingPersists()} instead of
     * being silently dropped while the UI claims "saved".
     */
    private static final Set<String> pendingPersistFields =
            ConcurrentHashMap.newKeySet();
    private static final Set<String> persistFailureLogged =
            ConcurrentHashMap.newKeySet();

    /**
     * Fields edited live but not yet persisted (inside the settings
     * debounce, R3-06). A config reload must not clobber these either:
     * refresh() preserves them like pending-persist fields, and the
     * debouncer then writes the user's value, not the reverted one.
     */
    private static final Set<String> dirtyFields = ConcurrentHashMap.newKeySet();

    public static void markDirty(String fieldId) {
        if (fieldId != null) dirtyFields.add(fieldId);
    }

    public static void clearDirty(String fieldId) {
        if (fieldId != null) dirtyFields.remove(fieldId);
    }

    /** Fields currently live-only because their file write has not landed. */
    public static Set<String> pendingPersistFields() {
        return Set.copyOf(pendingPersistFields);
    }

    /**
     * Retry every queued field write once.
     * @return how many fields are still pending after the retry
     */
    public static int retryPendingPersists() {
        for (String fieldId : Set.copyOf(pendingPersistFields)) {
            persistField(fieldId);
        }
        return pendingPersistFields.size();
    }

    /**
     * Re-read specs into the snapshot; unloaded specs keep prior values.
     * Fields with a pending (failed) persist keep their live snapshot
     * value across the reload, so a retry writes the user's value and
     * not the reverted TOML value.
     */
    public static void refresh() {
        java.util.Map<String, Object> pendingLive = new java.util.HashMap<>();
        java.util.Set<String> preserve = new java.util.HashSet<>(pendingPersistFields);
        preserve.addAll(dirtyFields);
        for (String fieldId : preserve) {
            Object v = snapshotValue(fieldId);
            if (v != null) pendingLive.put(fieldId, v);
        }
        refreshFromSpecs();
        pendingLive.forEach(VexorConfig::restoreSnapshotValue);
    }

    private static Object snapshotValue(String fieldId) {
        return switch (fieldId) {
            case "verbose_logging" -> verboseLogging;
            case "hide_behind_walls" -> hideBehindWalls;
            case "entity_draw_distance" -> entityDrawDistance;
            case "block_entity_draw_distance" -> blockEntityDrawDistance;
            case "distance_whitelist" -> distanceWhitelist;
            case "hide_backs" -> hideBacks;
            case "skip_empty_particles" -> skipEmptyParticles;
            case "skip_tutorial" -> skipTutorial;
            case "skip_fov_effect_when_off" -> skipFovEffectWhenOff;
            case "hide_popups" -> hidePopups;
            case "show_rain_and_snow" -> showRainAndSnow;
            case "particle_cap" -> particleCapPer50ms;
            case "immersive_render_scaling" -> immersiveRenderScaling;
            case "renderer_scheduler" -> rendererScheduler;
            case "renderer_rebuild_budget" -> rendererRebuildBudget;
            case "renderer_neighbour_dirty" -> rendererNeighbourDirty;
            case "merge_xp_orbs" -> mergeXpOrbs;
            case "xp_merge_radius" -> xpMergeRadius;
            case "xp_max_value" -> xpMaxValue;
            default -> null;
        };
    }

    private static void restoreSnapshotValue(String fieldId, Object v) {
        switch (fieldId) {
            case "verbose_logging" -> verboseLogging = (Boolean) v;
            case "hide_behind_walls" -> hideBehindWalls = (Boolean) v;
            case "entity_draw_distance" -> entityDrawDistance = (Integer) v;
            case "block_entity_draw_distance" -> blockEntityDrawDistance = (Integer) v;
            case "distance_whitelist" -> setDistanceWhitelist(castStringSet(v));
            case "hide_backs" -> hideBacks = (Boolean) v;
            case "skip_empty_particles" -> skipEmptyParticles = (Boolean) v;
            case "skip_tutorial" -> skipTutorial = (Boolean) v;
            case "skip_fov_effect_when_off" -> skipFovEffectWhenOff = (Boolean) v;
            case "hide_popups" -> hidePopups = (Boolean) v;
            case "show_rain_and_snow" -> showRainAndSnow = (Boolean) v;
            case "particle_cap" -> particleCapPer50ms = (Integer) v;
            case "immersive_render_scaling" -> immersiveRenderScaling = (Boolean) v;
            case "renderer_scheduler" -> rendererScheduler = (Boolean) v;
            case "renderer_rebuild_budget" -> rendererRebuildBudget = (Integer) v;
            case "renderer_neighbour_dirty" -> rendererNeighbourDirty = (Boolean) v;
            case "merge_xp_orbs" -> mergeXpOrbs = (Boolean) v;
            case "xp_merge_radius" -> xpMergeRadius = (Double) v;
            case "xp_max_value" -> xpMaxValue = (Integer) v;
            default -> { }
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<String> castStringSet(Object v) {
        return (Set<String>) v;
    }

    private static void refreshFromSpecs() {
        verboseLogging = read(VERBOSE_LOGGING::get, verboseLogging);
        hideBehindWalls = read(HIDE_BEHIND_WALLS::get, hideBehindWalls);
        entityDrawDistance = read(ENTITY_DRAW_DISTANCE::get, entityDrawDistance);
        blockEntityDrawDistance = read(BLOCK_ENTITY_DRAW_DISTANCE::get, blockEntityDrawDistance);
        String wl = read(DISTANCE_WHITELIST::get, null);
        if (wl == null) { /* not loaded: keep prior whitelist */ } else {
        java.util.HashSet<String> parsed = new java.util.HashSet<>();
        for (String part : wl.split(",")) {
            String id = part.trim().toLowerCase(java.util.Locale.ROOT);
            if (!id.isEmpty()) parsed.add(id);
        }
        distanceWhitelist = Set.copyOf(parsed);
        java.util.HashSet<net.minecraft.resources.ResourceLocation> ids = new java.util.HashSet<>();
        for (String id : parsed) {
            net.minecraft.resources.ResourceLocation rl =
                    net.minecraft.resources.ResourceLocation.tryParse(id);
            if (rl != null) ids.add(rl);
        }
        distanceWhitelistIds = Set.copyOf(ids);
        }
        hideBacks = read(HIDE_BACKS::get, hideBacks);
        skipEmptyParticles = read(SKIP_EMPTY_PARTICLES::get, skipEmptyParticles);
        skipTutorial = read(SKIP_TUTORIAL::get, skipTutorial);
        skipFovEffectWhenOff = read(SKIP_FOV_EFFECT_WHEN_OFF::get, skipFovEffectWhenOff);
        hidePopups = read(HIDE_POPUPS::get, hidePopups);
        showRainAndSnow = read(SHOW_RAIN_AND_SNOW::get, showRainAndSnow);
        particleCapPer50ms = read(PARTICLE_CAP_PER_50MS::get, particleCapPer50ms);
        immersiveRenderScaling = read(IMMERSIVE_RENDER_SCALING::get, immersiveRenderScaling);
        rendererScheduler = read(RENDERER_SCHEDULER::get, rendererScheduler);
        rendererRebuildBudget = read(RENDERER_REBUILD_BUDGET::get, rendererRebuildBudget);
        rendererNeighbourDirty = read(RENDERER_NEIGHBOUR_DIRTY::get, rendererNeighbourDirty);
        mergeXpOrbs = read(MERGE_XP_ORBS::get, mergeXpOrbs);
        xpMergeRadius = read(XP_MERGE_RADIUS::get, xpMergeRadius);
        xpMaxValue = read(XP_MAX_VALUE::get, xpMaxValue);
    }

    /**
     * Persist ONE field from the snapshot to its TOML spec value. There is
     * deliberately no wholesale persist: writing every field because one
     * slider moved could overwrite a config reload (or a hand edit) that
     * landed while the settings screen was open. Slider writes are
     * debounced by the screen via {@link ConfigWriteLogic.Debouncer};
     * each due field is written exactly once through here.
     *
     * <p>Honest result: returns true only when the owning spec is loaded,
     * the set did not throw, and reading the value back matches the
     * snapshot. On any failure the field is queued in
     * {@link #pendingPersistFields()} for retry and false is returned, so
     * callers must not claim "saved" — the live snapshot still applies
     * this session, but the file does not have it yet.
     *
     * @param fieldId settings-catalogue id, e.g. "entity_draw_distance"
     * @return true only if the value was set, the spec was saved to
     *         disk ({@code spec.save()}), and read-back matches
     */
    public static boolean persistField(String fieldId) {
        if (fieldId == null) return false;
        Boolean ok = switch (fieldId) {
            case "verbose_logging" -> write(CLIENT_SPEC, VERBOSE_LOGGING, verboseLogging);
            case "hide_behind_walls" -> write(CLIENT_SPEC, HIDE_BEHIND_WALLS, hideBehindWalls);
            case "entity_draw_distance" ->
                    write(CLIENT_SPEC, ENTITY_DRAW_DISTANCE, entityDrawDistance);
            case "block_entity_draw_distance" ->
                    write(CLIENT_SPEC, BLOCK_ENTITY_DRAW_DISTANCE, blockEntityDrawDistance);
            case "distance_whitelist" -> writeWhitelist();
            case "hide_backs" -> write(CLIENT_SPEC, HIDE_BACKS, hideBacks);
            case "skip_empty_particles" ->
                    write(CLIENT_SPEC, SKIP_EMPTY_PARTICLES, skipEmptyParticles);
            case "skip_tutorial" -> write(CLIENT_SPEC, SKIP_TUTORIAL, skipTutorial);
            case "skip_fov_effect_when_off" ->
                    write(CLIENT_SPEC, SKIP_FOV_EFFECT_WHEN_OFF, skipFovEffectWhenOff);
            case "hide_popups" -> write(CLIENT_SPEC, HIDE_POPUPS, hidePopups);
            case "show_rain_and_snow" ->
                    write(CLIENT_SPEC, SHOW_RAIN_AND_SNOW, showRainAndSnow);
            case "particle_cap" -> write(CLIENT_SPEC, PARTICLE_CAP_PER_50MS, particleCapPer50ms);
            case "immersive_render_scaling" ->
                    write(CLIENT_SPEC, IMMERSIVE_RENDER_SCALING, immersiveRenderScaling);
            case "renderer_scheduler" -> write(CLIENT_SPEC, RENDERER_SCHEDULER, rendererScheduler);
            case "renderer_rebuild_budget" -> write(CLIENT_SPEC, RENDERER_REBUILD_BUDGET, rendererRebuildBudget);
            case "renderer_neighbour_dirty" -> write(CLIENT_SPEC, RENDERER_NEIGHBOUR_DIRTY, rendererNeighbourDirty);
            case "merge_xp_orbs" -> write(COMMON_SPEC, MERGE_XP_ORBS, mergeXpOrbs);
            case "xp_merge_radius" -> write(COMMON_SPEC, XP_MERGE_RADIUS, xpMergeRadius);
            case "xp_max_value" -> write(COMMON_SPEC, XP_MAX_VALUE, xpMaxValue);
            default -> null;
        };
        if (ok == null) return false; // unknown field id
        if (ok) {
            dirtyFields.remove(fieldId);
            pendingPersistFields.remove(fieldId);
            persistFailureLogged.remove(fieldId);
        } else {
            pendingPersistFields.add(fieldId);
            if (persistFailureLogged.add(fieldId)) {
                LOGGER.warn("VEXOR config: could not save field '{}' to file "
                        + "(spec not loaded or write failed); live value applies "
                        + "this session and the write is queued for retry", fieldId);
            }
        }
        return ok;
    }

    private static <T> boolean write(ModConfigSpec spec,
                                     ModConfigSpec.ConfigValue<T> value, T snapshot) {
        try {
            if (!spec.isLoaded()) return false;
            value.set(snapshot);
            // R3-02: set() alone never writes to disk ("without ...
            // writing the config to disk" — NeoForge ConfigValue.set
            // javadoc). save() is the disk write; a throw here means
            // NOT saved, so callers queue a retry and must not claim
            // "(live, saved)".
            spec.save();
            T back = value.get();
            return snapshot == null ? back == null : snapshot.equals(back);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static boolean writeWhitelist() {
        // Sorted join: deterministic TOML, no churn between saves.
        java.util.List<String> sorted = new java.util.ArrayList<>(distanceWhitelist);
        java.util.Collections.sort(sorted);
        if (!write(CLIENT_SPEC, DISTANCE_WHITELIST, String.join(",", sorted))) {
            return false;
        }
        // Read-back already matched the exact string written.
        return true;
    }

    private static <T> T read(Supplier<T> getter, T fallback) {
        try {
            T v = getter.get();
            return v == null ? fallback : v;
        } catch (RuntimeException | LinkageError e) {
            return fallback; // config not loaded yet: keep safe default
        }
    }
}
