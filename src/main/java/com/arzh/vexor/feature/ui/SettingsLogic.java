package com.arzh.vexor.feature.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Pure settings model for the VEXOR settings screen: the option catalogue,
 * search, slider maths, value formatting, whitelist parsing, scroll maths
 * and an immutable {@link Values} snapshot. No Minecraft classes, no file
 * I/O, no config access — the client screen is a thin adapter that copies
 * {@link Values} to and from the {@code VexorConfig} volatile snapshot.
 *
 * <p>Defaults and ranges here mirror {@code VexorConfig}'s spec defaults
 * exactly. If a spec default or range changes there, change it here too;
 * {@link Values} clamps every numeric field into its spec range so the
 * screen can never write an out-of-range snapshot value.
 *
 * <p>Persistence note: this class knows nothing about the TOML config
 * files. The screen writes each changed field to the live snapshot and
 * persists that one field via {@code VexorConfig.persistField} (slider
 * writes debounced); there is no wholesale save.
 */
public final class SettingsLogic {

    private SettingsLogic() {}

    /** Settings tabs, in display order. */
    public enum Tab {
        CULLING("Culling"),
        VISUAL("Visual"),
        TWEAKS("Tweaks"),
        XP_ORBS("XP Orbs"),
        ADAPTIVE("Adaptive");

        private final String label;

        Tab(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** Which config file a value belongs to (shown to the user as a hint). */
    public enum Scope {
        CLIENT,
        COMMON
    }

    /** Control kind the screen should render for an option. */
    public enum Kind {
        TOGGLE,
        INT_SLIDER,
        DOUBLE_SLIDER,
        TEXT
    }

    /**
     * One catalogue entry.
     *
     * @param id stable key, also the {@link Values} accessor key
     * @param gateModule early-kill/safe-mode module id that can override
     *        this option, or {@code ""} when no module gate applies
     * @param min slider minimum (numeric kinds only)
     * @param max slider maximum (numeric kinds only)
     * @param step slider snap step (numeric kinds only)
     * @param defaultBool default for {@link Kind#TOGGLE}
     * @param defaultNumber default for the slider kinds
     */
    public record OptionDef(
            String id,
            Tab tab,
            Scope scope,
            Kind kind,
            String label,
            String help,
            String keywords,
            String gateModule,
            double min,
            double max,
            double step,
            boolean defaultBool,
            double defaultNumber) {

        public OptionDef {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(tab, "tab");
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(label, "label");
            help = help == null ? "" : help;
            keywords = keywords == null ? "" : keywords;
            gateModule = gateModule == null ? "" : gateModule;
            if (kind == Kind.INT_SLIDER || kind == Kind.DOUBLE_SLIDER) {
                if (!(max > min) || !(step > 0)) {
                    throw new IllegalArgumentException(
                            "slider " + id + " needs max > min and step > 0");
                }
            }
        }

        public boolean isNumeric() {
            return kind == Kind.INT_SLIDER || kind == Kind.DOUBLE_SLIDER;
        }
    }

    private static OptionDef toggle(String id, Tab tab, Scope scope, String label,
            String help, String keywords, String gateModule, boolean defaultBool) {
        return new OptionDef(id, tab, scope, Kind.TOGGLE, label, help, keywords,
                gateModule, 0, 1, 1, defaultBool, defaultBool ? 1 : 0);
    }

    private static OptionDef intSlider(String id, Tab tab, Scope scope, String label,
            String help, String keywords, String gateModule,
            int min, int max, int step, int defaultValue) {
        return new OptionDef(id, tab, scope, Kind.INT_SLIDER, label, help, keywords,
                gateModule, min, max, step, false, defaultValue);
    }

    private static OptionDef doubleSlider(String id, Tab tab, Scope scope, String label,
            String help, String keywords, String gateModule,
            double min, double max, double step, double defaultValue) {
        return new OptionDef(id, tab, scope, Kind.DOUBLE_SLIDER, label, help, keywords,
                gateModule, min, max, step, false, defaultValue);
    }

    /**
     * The full catalogue, grouped by tab in display order. Every entry maps
     * 1:1 onto an existing {@code VexorConfig} snapshot field — the screen
     * invents no settings of its own.
     */
    private static final List<OptionDef> CATALOG = List.of(
            // ---- Culling ----
            toggle("hide_behind_walls", Tab.CULLING, Scope.CLIENT,
                    "Hide mobs behind walls",
                    "Do not draw mobs fully behind solid walls. They still exist and tick.",
                    "occlusion entity hidden wall", "entity-occlusion", true),
            intSlider("entity_draw_distance", Tab.CULLING, Scope.CLIENT,
                    "Mob draw distance",
                    "Do not draw mobs farther than this. Players, bosses and named mobs always draw. 0 = no limit.",
                    "entity distance far range", "distance-culling", 0, 512, 4, 80),
            intSlider("block_entity_draw_distance", Tab.CULLING, Scope.CLIENT,
                    "Block entity draw distance",
                    "Do not draw chests, signs, banners and similar farther than this. 0 = no limit.",
                    "chest sign banner distance far range", "distance-culling", 0, 512, 4, 80),
            new OptionDef("distance_whitelist", Tab.CULLING, Scope.CLIENT, Kind.TEXT,
                    "Always-draw list",
                    "Comma-separated ids exempt from distance culling only (wall/back culling still applies), e.g. minecraft:villager",
                    "whitelist exempt exception always", "distance-culling",
                    0, 1, 1, false, 0),
            toggle("immersive_render_scaling", Tab.CULLING, Scope.CLIENT,
                    "Far animal render scaling (opt-in)",
                    "Off by default. Far passive animals are drawn on fewer frames; they still tick normally. Never set by adaptive presets.",
                    "immersive far animal distance render scaling opt-in", "immersive-render", false),
            toggle("hide_backs", Tab.CULLING, Scope.CLIENT,
                    "Hide painting / frame backs",
                    "Do not draw paintings and item frames when you are behind them.",
                    "painting item frame back", "extra-culling", true),
            // ---- Visual ----
            toggle("show_rain_and_snow", Tab.VISUAL, Scope.CLIENT,
                    "Show rain and snow",
                    "Visual only; weather still happens either way.",
                    "weather rain snow storm", "popups-weather", true),
            toggle("hide_popups", Tab.VISUAL, Scope.CLIENT,
                    "Hide popup toasts",
                    "Hide advancement and recipe popups. Hidden popups are dropped, not queued.",
                    "toast popup advancement recipe notification", "popups-weather", false),
            intSlider("particle_cap", Tab.VISUAL, Scope.CLIENT,
                    "Particle cap",
                    "Max new particles per 50 ms window (enforced at 90% for headroom; bursts across a window edge can briefly pass more). Visual only. 0 = no limit.",
                    "particle limit budget spawn", "particle-cap", 0, 100000, 250, 0),
            // ---- Tweaks ----
            toggle("skip_empty_particles", Tab.TWEAKS, Scope.CLIENT,
                    "Skip empty particles",
                    "Skip spawning empty (null) particles.",
                    "particle null empty skip", "small-skips", true),
            toggle("skip_fov_effect_when_off", Tab.TWEAKS, Scope.CLIENT,
                    "Skip FOV maths when off",
                    "Skip the field-of-view effect calculation when the FOV effect setting is already off.",
                    "fov field of view sprint", "small-skips", true),
            toggle("skip_tutorial", Tab.TWEAKS, Scope.CLIENT,
                    "Skip tutorial popups",
                    "Skip the new-player tutorial popups.",
                    "tutorial new player hint", "small-skips", false),
            toggle("verbose_logging", Tab.TWEAKS, Scope.CLIENT,
                    "Verbose boot logging",
                    "Extra VEXOR detail in the log at startup. Takes effect next boot.",
                    "log debug verbose boot", "", false),
            // ---- XP Orbs (COMMON: the server's copy wins on a server) ----
            toggle("merge_xp_orbs", Tab.XP_ORBS, Scope.COMMON,
                    "Merge XP orbs",
                    "Merge nearby experience orbs into fewer, bigger orbs. Total XP is preserved exactly. On a server, the server's setting wins.",
                    "xp experience orb merge server", "xp-orb-merge", true),
            doubleSlider("xp_merge_radius", Tab.XP_ORBS, Scope.COMMON,
                    "XP merge radius",
                    "How close orbs must be to merge, in blocks. On a server, the server's setting wins.",
                    "xp experience orb radius distance server", "xp-orb-merge",
                    0.5, 8.0, 0.1, 2.0),
            intSlider("xp_max_value", Tab.XP_ORBS, Scope.COMMON,
                    "Biggest merged orb",
                    "Biggest single orb value merging may create. On a server, the server's setting wins.",
                    "xp experience orb max value cap server", "xp-orb-merge",
                    1, 32767, 1, 1000));

    /** Every option, in catalogue order. Unmodifiable. */
    public static List<OptionDef> catalog() {
        return CATALOG;
    }

    /** Options on one tab, in catalogue order. */
    public static List<OptionDef> optionsForTab(Tab tab) {
        List<OptionDef> out = new ArrayList<>();
        for (OptionDef def : CATALOG) {
            if (def.tab() == tab) out.add(def);
        }
        return List.copyOf(out);
    }

    /** Catalogue entry by id; throws on an unknown id (a programming error). */
    public static OptionDef byId(String id) {
        for (OptionDef def : CATALOG) {
            if (def.id().equals(id)) return def;
        }
        throw new IllegalArgumentException("unknown option id: " + id);
    }

    /**
     * Search across all tabs. Every whitespace-separated token must match
     * somewhere (label, keywords, id, tab name or help); better matches
     * (label prefix, then label, then keywords, then help) rank first and
     * catalogue order breaks ties. A blank query returns the whole
     * catalogue — the screen shows the selected tab instead in that case.
     */
    public static List<OptionDef> search(String query) {
        List<String> tokens = tokenize(query);
        if (tokens.isEmpty()) return CATALOG;
        record Scored(OptionDef def, int score, int index) {}
        List<Scored> hits = new ArrayList<>();
        for (int i = 0; i < CATALOG.size(); i++) {
            OptionDef def = CATALOG.get(i);
            int total = 0;
            boolean allMatch = true;
            for (String token : tokens) {
                int score = tokenScore(def, token);
                if (score < 0) {
                    allMatch = false;
                    break;
                }
                total += score;
            }
            if (allMatch) hits.add(new Scored(def, total, i));
        }
        hits.sort(Comparator.comparingInt(Scored::score).thenComparingInt(Scored::index));
        List<OptionDef> out = new ArrayList<>(hits.size());
        for (Scored hit : hits) out.add(hit.def());
        return List.copyOf(out);
    }

    private static List<String> tokenize(String query) {
        if (query == null || query.isBlank()) return List.of();
        List<String> tokens = new ArrayList<>();
        for (String part : query.toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!part.isEmpty()) tokens.add(part);
        }
        return tokens;
    }

    /** Lower is better; -1 means the token does not match this option. */
    private static int tokenScore(OptionDef def, String token) {
        String label = def.label().toLowerCase(Locale.ROOT);
        if (label.startsWith(token)) return 0;
        if (label.contains(token)) return 1;
        if (def.keywords().contains(token)
                || def.id().contains(token)
                || def.tab().label().toLowerCase(Locale.ROOT).contains(token)) {
            return 2;
        }
        if (def.help().toLowerCase(Locale.ROOT).contains(token)) return 3;
        return -1;
    }

    // ------------------------------------------------------------------
    // Immutable values snapshot (mirrors the VexorConfig snapshot fields)
    // ------------------------------------------------------------------

    /**
     * One immutable copy of every setting the screen edits. Numeric fields
     * are clamped into their spec ranges on construction and a NaN merge
     * radius falls back to the default, so a {@code Values} is always safe
     * to copy into the live snapshot.
     */
    public record Values(
            boolean verboseLogging,
            boolean hideBehindWalls,
            int entityDrawDistance,
            int blockEntityDrawDistance,
            Set<String> distanceWhitelist,
            boolean hideBacks,
            boolean skipEmptyParticles,
            boolean skipTutorial,
            boolean skipFovEffectWhenOff,
            boolean hidePopups,
            boolean showRainAndSnow,
            int particleCapPer50ms,
            boolean mergeXpOrbs,
            double xpMergeRadius,
            int xpMaxValue,
            boolean immersiveRenderScaling) {

        public Values {
            distanceWhitelist = distanceWhitelist == null
                    ? Set.of() : Set.copyOf(distanceWhitelist);
            entityDrawDistance = clampInt(entityDrawDistance, 0, 512);
            blockEntityDrawDistance = clampInt(blockEntityDrawDistance, 0, 512);
            particleCapPer50ms = clampInt(particleCapPer50ms, 0, 100000);
            xpMergeRadius = Double.isNaN(xpMergeRadius)
                    ? 2.0 : clampDouble(xpMergeRadius, 0.5, 8.0);
            xpMaxValue = clampInt(xpMaxValue, 1, 32767);
        }

        /** Spec defaults; identical to a fresh config file. */
        public static Values defaults() {
            return new Values(false, true, 80, 80, Set.of(), true, true, false,
                    true, false, true, 0, true, 2.0, 1000, false);
        }
    }

    /** Current toggle value for an option id. */
    public static boolean getBool(Values values, String id) {
        return switch (id) {
            case "verbose_logging" -> values.verboseLogging();
            case "hide_behind_walls" -> values.hideBehindWalls();
            case "hide_backs" -> values.hideBacks();
            case "skip_empty_particles" -> values.skipEmptyParticles();
            case "skip_tutorial" -> values.skipTutorial();
            case "skip_fov_effect_when_off" -> values.skipFovEffectWhenOff();
            case "hide_popups" -> values.hidePopups();
            case "show_rain_and_snow" -> values.showRainAndSnow();
            case "merge_xp_orbs" -> values.mergeXpOrbs();
            case "immersive_render_scaling" -> values.immersiveRenderScaling();
            default -> throw new IllegalArgumentException("not a toggle option: " + id);
        };
    }

    /** Current numeric value for a slider option id. */
    public static double getNumber(Values values, String id) {
        return switch (id) {
            case "entity_draw_distance" -> values.entityDrawDistance();
            case "block_entity_draw_distance" -> values.blockEntityDrawDistance();
            case "particle_cap" -> values.particleCapPer50ms();
            case "xp_merge_radius" -> values.xpMergeRadius();
            case "xp_max_value" -> values.xpMaxValue();
            default -> throw new IllegalArgumentException("not a slider option: " + id);
        };
    }

    /** Copy of {@code values} with one toggle replaced. */
    public static Values withBool(Values values, String id, boolean value) {
        return switch (id) {
            case "verbose_logging" -> copy(values, value, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
            case "hide_behind_walls" -> copy(values, null, value, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
            case "hide_backs" -> copy(values, null, null, null, null, null, value, null, null, null, null, null, null, null, null, null, null);
            case "skip_empty_particles" -> copy(values, null, null, null, null, null, null, value, null, null, null, null, null, null, null, null, null);
            case "skip_tutorial" -> copy(values, null, null, null, null, null, null, null, value, null, null, null, null, null, null, null, null);
            case "skip_fov_effect_when_off" -> copy(values, null, null, null, null, null, null, null, null, value, null, null, null, null, null, null, null);
            case "hide_popups" -> copy(values, null, null, null, null, null, null, null, null, null, value, null, null, null, null, null, null);
            case "show_rain_and_snow" -> copy(values, null, null, null, null, null, null, null, null, null, null, value, null, null, null, null, null);
            case "merge_xp_orbs" -> copy(values, null, null, null, null, null, null, null, null, null, null, null, null, value, null, null, null);
            case "immersive_render_scaling" -> copy(values, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, value);
            default -> throw new IllegalArgumentException("not a toggle option: " + id);
        };
    }

    /** Copy of {@code values} with one slider value replaced (clamped). */
    public static Values withNumber(Values values, String id, double value) {
        OptionDef def = byId(id);
        double snapped = snap(value, def);
        return switch (id) {
            case "entity_draw_distance" -> copy(values, null, null, (int) Math.round(snapped), null, null, null, null, null, null, null, null, null, null, null, null, null);
            case "block_entity_draw_distance" -> copy(values, null, null, null, (int) Math.round(snapped), null, null, null, null, null, null, null, null, null, null, null, null);
            case "particle_cap" -> copy(values, null, null, null, null, null, null, null, null, null, null, null, (int) Math.round(snapped), null, null, null, null);
            case "xp_merge_radius" -> copy(values, null, null, null, null, null, null, null, null, null, null, null, null, null, snapped, null, null);
            case "xp_max_value" -> copy(values, null, null, null, null, null, null, null, null, null, null, null, null, null, null, (int) Math.round(snapped), null);
            default -> throw new IllegalArgumentException("not a slider option: " + id);
        };
    }

    /** Copy of {@code values} with the always-draw list replaced. */
    public static Values withWhitelist(Values values, Set<String> whitelist) {
        return copy(values, null, null, null, null, whitelist, null, null, null, null, null, null, null, null, null, null, null);
    }

    /** Copy of {@code values} with the given options reset to their defaults. */
    public static Values withDefaults(Values values, List<OptionDef> options) {
        Values out = values;
        for (OptionDef def : options) {
            out = switch (def.kind()) {
                case TOGGLE -> withBool(out, def.id(), def.defaultBool());
                case INT_SLIDER, DOUBLE_SLIDER ->
                        withNumber(out, def.id(), def.defaultNumber());
                case TEXT -> withWhitelist(out, Set.of());
            };
        }
        return out;
    }

    /** Whether one option currently differs from its default. */
    public static boolean isChanged(Values values, OptionDef def) {
        return switch (def.kind()) {
            case TOGGLE -> getBool(values, def.id()) != def.defaultBool();
            case INT_SLIDER, DOUBLE_SLIDER ->
                    Double.compare(getNumber(values, def.id()), def.defaultNumber()) != 0;
            case TEXT -> !values.distanceWhitelist().isEmpty();
        };
    }

    /** How many options differ from their defaults (footer summary). */
    public static int changedCount(Values values) {
        int count = 0;
        for (OptionDef def : CATALOG) {
            if (isChanged(values, def)) count++;
        }
        return count;
    }

    /**
     * Field-by-field copy where a {@code null} argument keeps the old
     * value. One place to update if {@link Values} ever gains a field,
     * instead of fifteen near-identical record constructions.
     */
    private static Values copy(Values v,
            Boolean verboseLogging, Boolean hideBehindWalls,
            Integer entityDrawDistance, Integer blockEntityDrawDistance,
            Set<String> distanceWhitelist, Boolean hideBacks,
            Boolean skipEmptyParticles, Boolean skipTutorial,
            Boolean skipFovEffectWhenOff, Boolean hidePopups,
            Boolean showRainAndSnow, Integer particleCapPer50ms,
            Boolean mergeXpOrbs, Double xpMergeRadius, Integer xpMaxValue,
            Boolean immersiveRenderScaling) {
        return new Values(
                verboseLogging != null ? verboseLogging : v.verboseLogging(),
                hideBehindWalls != null ? hideBehindWalls : v.hideBehindWalls(),
                entityDrawDistance != null ? entityDrawDistance : v.entityDrawDistance(),
                blockEntityDrawDistance != null
                        ? blockEntityDrawDistance : v.blockEntityDrawDistance(),
                distanceWhitelist != null ? distanceWhitelist : v.distanceWhitelist(),
                hideBacks != null ? hideBacks : v.hideBacks(),
                skipEmptyParticles != null ? skipEmptyParticles : v.skipEmptyParticles(),
                skipTutorial != null ? skipTutorial : v.skipTutorial(),
                skipFovEffectWhenOff != null
                        ? skipFovEffectWhenOff : v.skipFovEffectWhenOff(),
                hidePopups != null ? hidePopups : v.hidePopups(),
                showRainAndSnow != null ? showRainAndSnow : v.showRainAndSnow(),
                particleCapPer50ms != null ? particleCapPer50ms : v.particleCapPer50ms(),
                mergeXpOrbs != null ? mergeXpOrbs : v.mergeXpOrbs(),
                xpMergeRadius != null ? xpMergeRadius : v.xpMergeRadius(),
                xpMaxValue != null ? xpMaxValue : v.xpMaxValue(),
                immersiveRenderScaling != null
                        ? immersiveRenderScaling : v.immersiveRenderScaling());
    }

    // ------------------------------------------------------------------
    // Slider maths
    // ------------------------------------------------------------------

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Clamp into {@code [min, max]}; NaN falls back to {@code min}. */
    public static double clampDouble(double value, double min, double max) {
        if (Double.isNaN(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Clamp then snap to the option's step grid (anchored at the minimum).
     * NaN becomes the option default rather than a surprise extreme.
     * Opening the screen never calls this on stored values, so a hand-edited
     * config value off the step grid survives until the user drags.
     */
    public static double snap(double value, OptionDef def) {
        if (Double.isNaN(value)) return def.defaultNumber();
        double clamped = clampDouble(value, def.min(), def.max());
        double steps = Math.round((clamped - def.min()) / def.step());
        double snapped = def.min() + steps * def.step();
        snapped = clampDouble(snapped, def.min(), def.max());
        // Kill binary noise like 2.3000000000000003 from 0.1-sized steps.
        return Math.round(snapped * 1_000_000.0) / 1_000_000.0;
    }

    /** Slider handle position for a value, in {@code [0, 1]}. */
    public static double fractionFor(double value, OptionDef def) {
        if (Double.isNaN(value)) return fractionFor(def.defaultNumber(), def);
        return clampDouble((value - def.min()) / (def.max() - def.min()), 0.0, 1.0);
    }

    /** Snapped slider value for a handle position in {@code [0, 1]}. */
    public static double valueFromFraction(double fraction, OptionDef def) {
        double f = Double.isNaN(fraction) ? 0.0 : clampDouble(fraction, 0.0, 1.0);
        return snap(def.min() + f * (def.max() - def.min()), def);
    }

    /** {@link #valueFromFraction} for the integer sliders. */
    public static int intValueFromFraction(double fraction, OptionDef def) {
        return (int) Math.round(valueFromFraction(fraction, def));
    }

    // ------------------------------------------------------------------
    // Display formatting
    // ------------------------------------------------------------------

    /** Plain-words value for a toggle button. */
    public static String formatBool(boolean value) {
        return value ? "On" : "Off";
    }

    /** Plain-words value for a slider handle / default hint. */
    public static String formatNumber(OptionDef def, double value) {
        return switch (def.id()) {
            case "entity_draw_distance", "block_entity_draw_distance" ->
                    value <= 0 ? "No limit" : Math.round(value) + " blocks";
            case "particle_cap" ->
                    value <= 0 ? "No limit" : Math.round(value) + " / 50 ms";
            case "xp_merge_radius" ->
                    String.format(Locale.ROOT, "%.1f blocks", value);
            case "xp_max_value" -> Math.round(value) + " XP";
            default -> def.kind() == Kind.DOUBLE_SLIDER
                    ? String.format(Locale.ROOT, "%.1f", value)
                    : Long.toString(Math.round(value));
        };
    }

    /** Default value in the same plain words, for tooltips. */
    public static String formatDefault(OptionDef def) {
        return switch (def.kind()) {
            case TOGGLE -> formatBool(def.defaultBool());
            case INT_SLIDER, DOUBLE_SLIDER -> formatNumber(def, def.defaultNumber());
            case TEXT -> "empty";
        };
    }

    // ------------------------------------------------------------------
    // Always-draw list (whitelist) text
    // ------------------------------------------------------------------

    /**
     * Parse the comma-separated always-draw list: trimmed, lower-cased,
     * de-duplicated, order preserved. Entries containing whitespace cannot
     * be ids and are dropped (see {@link #whitelistDroppedCount}).
     */
    public static Set<String> parseWhitelist(String text) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (text == null) return Set.of();
        for (String part : text.split(",")) {
            String id = part.trim().toLowerCase(Locale.ROOT);
            if (!id.isEmpty() && !containsWhitespace(id)) out.add(id);
        }
        return Set.copyOf(out);
    }

    /** How many non-empty entries {@link #parseWhitelist} would drop. */
    public static int whitelistDroppedCount(String text) {
        if (text == null) return 0;
        int dropped = 0;
        for (String part : text.split(",")) {
            String id = part.trim().toLowerCase(Locale.ROOT);
            if (!id.isEmpty() && containsWhitespace(id)) dropped++;
        }
        return dropped;
    }

    /**
     * Stable display text for the list. Sorted, because the snapshot set
     * has no order — showing it unsorted would shuffle the text on every
     * screen open even when nothing changed.
     */
    public static String formatWhitelist(Set<String> whitelist) {
        if (whitelist == null || whitelist.isEmpty()) return "";
        return String.join(", ", new TreeSet<>(whitelist));
    }

    private static boolean containsWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Scroll + autosave timing (pure, so the screen stays a thin adapter)
    // ------------------------------------------------------------------

    /** Furthest the list may scroll; 0 when everything fits. */
    public static double maxScroll(double contentHeight, double viewportHeight) {
        return Math.max(0.0, contentHeight - Math.max(0.0, viewportHeight));
    }

    public static double clampScroll(double scroll, double contentHeight,
            double viewportHeight) {
        if (Double.isNaN(scroll)) return 0.0;
        return clampDouble(scroll, 0.0, maxScroll(contentHeight, viewportHeight));
    }

    /**
     * New scroll target after a mouse-wheel notch. Positive
     * {@code scrollY} (wheel up) moves toward the top, matching vanilla.
     */
    public static double wheelTarget(double currentTarget, double scrollY,
            double contentHeight, double viewportHeight) {
        double delta = Double.isNaN(scrollY) ? 0.0 : scrollY * 28.0;
        return clampScroll(currentTarget - delta, contentHeight, viewportHeight);
    }

    /**
     * One frame of smooth scrolling: exponential approach toward the
     * target, frame-rate independent. Snaps the last fraction of a pixel
     * so the list truly settles instead of creeping forever.
     */
    public static double smoothScroll(double current, double target, long elapsedMs) {
        if (elapsedMs <= 0) return current;
        double diff = target - current;
        if (Math.abs(diff) < 0.05) return target;
        double alpha = 1.0 - Math.exp(-elapsedMs / 90.0);
        return current + diff * alpha;
    }

    /**
     * Whether a debounced autosave (the always-draw text field) is due:
     * dirty, and quiet for at least {@code delayMs}. A clock that went
     * backwards never triggers a save.
     */
    public static boolean autosaveDue(boolean dirty, long lastChangeMs,
            long nowMs, long delayMs) {
        return dirty && nowMs >= lastChangeMs && nowMs - lastChangeMs >= delayMs;
    }
}
