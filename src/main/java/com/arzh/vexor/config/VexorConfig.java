package com.arzh.vexor.config;

import java.util.Set;
import java.util.function.Supplier;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Two-layer config: NeoForge CLIENT/COMMON specs with plain-words keys, plus a
 * volatile snapshot the render path reads without touching config internals.
 * Snapshot defaults mirror spec defaults, so reading before a config loads is
 * safe. Early-config gates (safe mode / killed modules) always win.
 */
public final class VexorConfig {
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

    /** Re-read specs into the snapshot; unloaded specs keep prior values. */
    public static void refresh() {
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
     * each due field is written exactly once through here. Unloaded specs
     * are skipped (the live snapshot still applies this session).
     *
     * @param fieldId settings-catalogue id, e.g. "entity_draw_distance"
     * @return false for an unknown field id
     */
    public static boolean persistField(String fieldId) {
        if (fieldId == null) return false;
        switch (fieldId) {
            case "verbose_logging" -> write(() -> VERBOSE_LOGGING.set(verboseLogging));
            case "hide_behind_walls" -> write(() -> HIDE_BEHIND_WALLS.set(hideBehindWalls));
            case "entity_draw_distance" -> write(() -> ENTITY_DRAW_DISTANCE.set(entityDrawDistance));
            case "block_entity_draw_distance" ->
                    write(() -> BLOCK_ENTITY_DRAW_DISTANCE.set(blockEntityDrawDistance));
            case "distance_whitelist" ->
                    write(() -> DISTANCE_WHITELIST.set(String.join(",", distanceWhitelist)));
            case "hide_backs" -> write(() -> HIDE_BACKS.set(hideBacks));
            case "skip_empty_particles" -> write(() -> SKIP_EMPTY_PARTICLES.set(skipEmptyParticles));
            case "skip_tutorial" -> write(() -> SKIP_TUTORIAL.set(skipTutorial));
            case "skip_fov_effect_when_off" ->
                    write(() -> SKIP_FOV_EFFECT_WHEN_OFF.set(skipFovEffectWhenOff));
            case "hide_popups" -> write(() -> HIDE_POPUPS.set(hidePopups));
            case "show_rain_and_snow" -> write(() -> SHOW_RAIN_AND_SNOW.set(showRainAndSnow));
            case "particle_cap" -> write(() -> PARTICLE_CAP_PER_50MS.set(particleCapPer50ms));
            case "merge_xp_orbs" -> write(() -> MERGE_XP_ORBS.set(mergeXpOrbs));
            case "xp_merge_radius" -> write(() -> XP_MERGE_RADIUS.set(xpMergeRadius));
            case "xp_max_value" -> write(() -> XP_MAX_VALUE.set(xpMaxValue));
            default -> { return false; }
        }
        return true;
    }

    private static void write(Runnable r){ try{r.run();}catch(RuntimeException|LinkageError ignored){} }
    private static <T> T read(Supplier<T> getter, T fallback) {
        try {
            T v = getter.get();
            return v == null ? fallback : v;
        } catch (RuntimeException | LinkageError e) {
            return fallback; // config not loaded yet: keep safe default
        }
    }
}
