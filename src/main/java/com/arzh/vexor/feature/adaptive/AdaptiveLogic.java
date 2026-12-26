package com.arzh.vexor.feature.adaptive;

/**
 * Pure hardware + mod-count scoring for adaptive defaults.
 *
 * <p>This class only scores; it reads no system properties, touches no game
 * state, and applies no settings. Callers detect the hardware, pass plain
 * numbers in, and decide what a tier means for their own feature. The same
 * inputs always produce the same result.
 *
 * <h2>The scale (Vexor's own, not a benchmark)</h2>
 * Capability is scored out of 100 from three weighted parts, each mapped by
 * piecewise-linear interpolation between the anchor points below and rounded
 * to the nearest point:
 *
 * <pre>
 * CPU, max 35      logical cores:  1-&gt;4, 2-&gt;9, 4-&gt;18, 6-&gt;24, 8-&gt;29,
 *                                   12-&gt;32, 16-&gt;34, 24+-&gt;35
 * Memory, max 35   allocated MB:   1024-&gt;2, 2048-&gt;6, 4096-&gt;13, 6144-&gt;19,
 *                                   8192-&gt;24, 12288-&gt;29, 16384-&gt;32,
 *                                   24576-&gt;34, 32768+-&gt;35
 * GPU, max 30      VRAM MB:        256-&gt;2, 512-&gt;4, 1024-&gt;8, 2048-&gt;13,
 *                                   4096-&gt;19, 6144-&gt;23, 8192-&gt;26,
 *                                   12288-&gt;28, 16384+-&gt;30
 * </pre>
 *
 * <p>Memory means memory actually available to the game (for example the
 * max heap), not total system RAM: a 32 GB machine launching with a 2 GB
 * heap is, for this purpose, a 2 GB machine. Core count is logical
 * processors, since that is what a caller can portably detect; it says
 * nothing about per-core speed, which is why CPU is only 35 of the 100.
 *
 * <p>Mod count is a load, not a capability, so it is subtracted rather than
 * blended in. The penalty is capped at 40 so a huge pack on strong hardware
 * still scores above the same pack on weak hardware:
 *
 * <pre>
 * Mod-load penalty, max 40   mods: 0-&gt;0, 10-&gt;1, 25-&gt;3, 50-&gt;6, 100-&gt;11,
 *                                   150-&gt;16, 200-&gt;20, 300-&gt;27, 400-&gt;33,
 *                                   500-&gt;38, 750+-&gt;40
 * </pre>
 *
 * <p>{@code effectiveScore = clamp(capabilityScore - modLoadPenalty, 0, 100)}
 * and the tier is read off the effective score:
 *
 * <pre>
 *   0-19 CONSTRAINED   20-39 LOW   40-59 BALANCED   60-79 HIGH   80-100 ULTRA
 * </pre>
 *
 * <h2>Unknown hardware</h2>
 * A value of {@code <= 0} for cores, memory, or VRAM means "could not
 * detect", not "zero". Unknown parts score a neutral half of their weight
 * (CPU 17, memory 17, GPU 15) so missing detection alone never forces the
 * lowest tier, and {@link Result#incompleteInputs()} flags that the score is
 * partly an estimate. A negative mod count is treated as 0.
 */
public final class AdaptiveLogic {
    public static final int MAX_CPU_SCORE = 35;
    public static final int MAX_MEMORY_SCORE = 35;
    public static final int MAX_GPU_SCORE = 30;
    public static final int MAX_CAPABILITY_SCORE =
            MAX_CPU_SCORE + MAX_MEMORY_SCORE + MAX_GPU_SCORE; // 100
    public static final int MAX_MOD_LOAD_PENALTY = 40;

    /** Neutral half-weight scores used when a part cannot be detected. */
    public static final int UNKNOWN_CPU_SCORE = 17;
    public static final int UNKNOWN_MEMORY_SCORE = 17;
    public static final int UNKNOWN_GPU_SCORE = 15;

    // Anchor tables: {input, score} pairs, ascending by input.
    private static final double[][] CPU_ANCHORS = {
            {1, 4}, {2, 9}, {4, 18}, {6, 24}, {8, 29}, {12, 32}, {16, 34}, {24, 35}};
    private static final double[][] MEMORY_ANCHORS = {
            {1024, 2}, {2048, 6}, {4096, 13}, {6144, 19}, {8192, 24},
            {12288, 29}, {16384, 32}, {24576, 34}, {32768, 35}};
    private static final double[][] GPU_ANCHORS = {
            {256, 2}, {512, 4}, {1024, 8}, {2048, 13}, {4096, 19},
            {6144, 23}, {8192, 26}, {12288, 28}, {16384, 30}};
    private static final double[][] MOD_ANCHORS = {
            {0, 0}, {10, 1}, {25, 3}, {50, 6}, {100, 11}, {150, 16},
            {200, 20}, {300, 27}, {400, 33}, {500, 38}, {750, 40}};

    /** Tier read off the effective (post-penalty) score; see class doc. */
    public enum Tier {
        CONSTRAINED, LOW, BALANCED, HIGH, ULTRA
    }

    /**
     * Full score breakdown, so a caller can show or log <em>why</em> a tier
     * was picked instead of only the final number.
     *
     * @param cpuScore         0..{@link #MAX_CPU_SCORE}
     * @param memoryScore      0..{@link #MAX_MEMORY_SCORE}
     * @param gpuScore         0..{@link #MAX_GPU_SCORE}
     * @param capabilityScore  cpu + memory + gpu, 0..100, before mod load
     * @param modLoadPenalty   0..{@link #MAX_MOD_LOAD_PENALTY}
     * @param effectiveScore   capability minus penalty, clamped to 0..100
     * @param tier             tier for {@code effectiveScore}
     * @param incompleteInputs true when any hardware part was unknown
     *                         ({@code <= 0}) and scored neutrally
     */
    public record Result(int cpuScore, int memoryScore, int gpuScore,
                         int capabilityScore, int modLoadPenalty,
                         int effectiveScore, Tier tier,
                         boolean incompleteInputs) {}

    private AdaptiveLogic() {}

    /**
     * Score one machine running one pack.
     *
     * @param logicalCores      logical processors, or {@code <= 0} if unknown
     * @param allocatedMemoryMb memory available to the game in MB (e.g. max
     *                          heap), or {@code <= 0} if unknown
     * @param vramMb            GPU video memory in MB, or {@code <= 0} if
     *                          unknown (common on integrated graphics)
     * @param modCount          loaded mod count; negative counts as 0
     */
    public static Result evaluate(int logicalCores, long allocatedMemoryMb,
                                  long vramMb, int modCount) {
        int cpu = cpuScore(logicalCores);
        int memory = memoryScore(allocatedMemoryMb);
        int gpu = gpuScore(vramMb);
        int capability = cpu + memory + gpu;
        int penalty = modLoadPenalty(modCount);
        int effective = clamp(capability - penalty, 0, MAX_CAPABILITY_SCORE);
        boolean incomplete = logicalCores <= 0 || allocatedMemoryMb <= 0 || vramMb <= 0;
        return new Result(cpu, memory, gpu, capability, penalty, effective,
                tierForScore(effective), incomplete);
    }

    /** CPU part of the scale; {@code <= 0} cores is unknown, scored neutral. */
    public static int cpuScore(int logicalCores) {
        if (logicalCores <= 0) return UNKNOWN_CPU_SCORE;
        return interpolate(CPU_ANCHORS, logicalCores);
    }

    /** Memory part of the scale; {@code <= 0} MB is unknown, scored neutral. */
    public static int memoryScore(long allocatedMemoryMb) {
        if (allocatedMemoryMb <= 0) return UNKNOWN_MEMORY_SCORE;
        return interpolate(MEMORY_ANCHORS, allocatedMemoryMb);
    }

    /** GPU part of the scale; {@code <= 0} MB VRAM is unknown, scored neutral. */
    public static int gpuScore(long vramMb) {
        if (vramMb <= 0) return UNKNOWN_GPU_SCORE;
        return interpolate(GPU_ANCHORS, vramMb);
    }

    /** Mod-load penalty, 0..{@link #MAX_MOD_LOAD_PENALTY}; negative is 0 mods. */
    public static int modLoadPenalty(int modCount) {
        if (modCount <= 0) return 0;
        return interpolate(MOD_ANCHORS, modCount);
    }

    /** Tier for an effective score; out-of-range scores clamp to the ends. */
    public static Tier tierForScore(int effectiveScore) {
        int score = clamp(effectiveScore, 0, MAX_CAPABILITY_SCORE);
        if (score >= 80) return Tier.ULTRA;
        if (score >= 60) return Tier.HIGH;
        if (score >= 40) return Tier.BALANCED;
        if (score >= 20) return Tier.LOW;
        return Tier.CONSTRAINED;
    }

    /**
     * Piecewise-linear interpolation over ascending anchors. Below the first
     * anchor the line runs from the origin to that anchor; above the last
     * anchor the score is capped at the last anchor's score.
     */
    private static int interpolate(double[][] anchors, double input) {
        double prevInput = 0.0;
        double prevScore = 0.0;
        for (double[] anchor : anchors) {
            if (input <= anchor[0]) {
                double span = anchor[0] - prevInput;
                double fraction = span == 0.0 ? 1.0 : (input - prevInput) / span;
                return (int) Math.round(prevScore + fraction * (anchor[1] - prevScore));
            }
            prevInput = anchor[0];
            prevScore = anchor[1];
        }
        return (int) Math.round(prevScore);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    // ------------------------------------------------------------------
    // Per-mod evaluation (VEXOR's own heuristic, documented, not measured)
    // ------------------------------------------------------------------

    /** Coarse mod categories guessed from id/name keywords only. */
    public enum ModCategory {
        RENDERER, WORLDGEN, ENTITY, CONTENT, LIBRARY, UNKNOWN
    }

    /**
     * One mod's evaluated load. {@code loadPoints} is VEXOR's own rough
     * weight (10 points = one "average mod" for the mod-load penalty), not
     * a measurement of that mod: nothing here profiles a mod, reads its
     * code, or knows its real cost. Keyword guessing will misclassify
     * some mods; the category is shown to the user so a wrong guess is
     * visible, and only the total feeds the recommendation.
     */
    public record ModEvaluation(String modId, String displayName,
                                ModCategory category, int loadPoints) {}

    /**
     * Evaluate one installed mod from its id and display name only.
     * Scoring (own heuristic): base 10; renderer/worldgen keywords 25;
     * entity/AI keywords 18; content keywords 14; library/API keywords 4;
     * unknown 10. VEXOR itself and the loader/minecraft entries score 0.
     */
    public static ModEvaluation evaluateMod(String modId, String displayName) {
        String id = modId == null ? "" : modId.trim().toLowerCase(java.util.Locale.ROOT);
        String name = displayName == null ? id : displayName;
        String hay = (id + " " + name.toLowerCase(java.util.Locale.ROOT));
        if (id.equals("vexor") || id.equals("minecraft") || id.equals("neoforge")
                || id.equals("forge") || id.equals("fabricloader")) {
            return new ModEvaluation(id, name, ModCategory.LIBRARY, 0);
        }
        if (containsAny(hay, "sodium", "embeddium", "rubidium", "iris", "oculus",
                "optifine", "renderer", "render", "shader", "culling", "entityculling")) {
            return new ModEvaluation(id, name, ModCategory.RENDERER, 25);
        }
        if (containsAny(hay, "worldgen", "terrain", "biome", "dimension", "structure",
                "noisium", "ksyxis", "chunk")) {
            return new ModEvaluation(id, name, ModCategory.WORLDGEN, 25);
        }
        if (containsAny(hay, "mob", "entity", "creature", "villager", "animal")) {
            return new ModEvaluation(id, name, ModCategory.ENTITY, 18);
        }
        if (containsAny(hay, "-lib", "lib-", "library", "api", "config", "architectury", "cloth")) {
            return new ModEvaluation(id, name, ModCategory.LIBRARY, 4);
        }
        if (containsAny(hay, "tech", "magic", "machine", "factory", "food", "decor",
                "weapon", "armor", "block", "item")) {
            return new ModEvaluation(id, name, ModCategory.CONTENT, 14);
        }
        return new ModEvaluation(id, name, ModCategory.UNKNOWN, 10);
    }

    private static boolean containsAny(String hay, String... needles) {
        for (String n : needles) if (hay.contains(n)) return true;
        return false;
    }

    /** Weighted mod count for {@link #evaluate}: total points / 10, rounded. */
    public static int weightedModCount(java.util.List<ModEvaluation> mods) {
        if (mods == null || mods.isEmpty()) return 0;
        long points = 0;
        for (ModEvaluation m : mods) if (m != null) points += Math.max(0, m.loadPoints());
        return (int) Math.round(points / 10.0);
    }

    // ------------------------------------------------------------------
    // Recommendation + VEXOR-config snapshot / diff / undo encoding
    // ------------------------------------------------------------------

    /**
     * Recommend a preset for a goal at a tier. Fastest/Best Video goals are
     * honoured as asked; Balanced adapts: constrained/low tiers get
     * Fastest, balanced tier gets Balanced, high/ultra get Best Video
     * only when the mod-load penalty is small, else Balanced.
     */
    public static PresetLogic.Preset recommend(PresetLogic.Preset goal, Result result) {
        if (goal == PresetLogic.Preset.BEST_FPS) return PresetLogic.Preset.BEST_FPS;
        if (goal == PresetLogic.Preset.BEST_LOOK) return PresetLogic.Preset.BEST_LOOK;
        if (result == null) return PresetLogic.Preset.BALANCED;
        return switch (result.tier()) {
            case CONSTRAINED, LOW -> PresetLogic.Preset.BEST_FPS;
            case BALANCED -> PresetLogic.Preset.BALANCED;
            case HIGH, ULTRA -> result.modLoadPenalty() <= 11
                    ? PresetLogic.Preset.BEST_LOOK : PresetLogic.Preset.BALANCED;
        };
    }

    /**
     * The VEXOR-owned config fields a preset may change. Vanilla options
     * (render distance, particles, clouds, graphics) are deliberately not
     * in here: the adaptive adapter only writes VEXOR's own config.
     */
    public record ConfigSnapshot(boolean hideBehindWalls, int entityDrawDistance,
                                 int blockEntityDrawDistance, boolean hideBacks,
                                 boolean showRainAndSnow, boolean skipEmptyParticles,
                                 boolean skipFovEffectWhenOff) {
        /** Encode for the undo file (plain key=value lines). */
        public java.util.Map<String, String> toMap() {
            java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
            m.put("hide_behind_walls", Boolean.toString(hideBehindWalls));
            m.put("entity_draw_distance", Integer.toString(entityDrawDistance));
            m.put("block_entity_draw_distance", Integer.toString(blockEntityDrawDistance));
            m.put("hide_backs", Boolean.toString(hideBacks));
            m.put("show_rain_and_snow", Boolean.toString(showRainAndSnow));
            m.put("skip_empty_particles", Boolean.toString(skipEmptyParticles));
            m.put("skip_fov_effect_when_off", Boolean.toString(skipFovEffectWhenOff));
            return m;
        }

        /** Decode an undo map; null when any field is missing/invalid. */
        public static ConfigSnapshot fromMap(java.util.Map<String, String> m) {
            if (m == null) return null;
            try {
                int entityDist = Integer.parseInt(m.get("entity_draw_distance").trim());
                int beDist = Integer.parseInt(m.get("block_entity_draw_distance").trim());
                // Same range as the config spec (0..512); a corrupt or
                // hand-edited undo file outside it is rejected whole.
                if (entityDist < 0 || entityDist > 512 || beDist < 0 || beDist > 512) {
                    return null;
                }
                return new ConfigSnapshot(
                        parseBool(m.get("hide_behind_walls")),
                        entityDist,
                        beDist,
                        parseBool(m.get("hide_backs")),
                        parseBool(m.get("show_rain_and_snow")),
                        parseBool(m.get("skip_empty_particles")),
                        parseBool(m.get("skip_fov_effect_when_off")));
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** Value of one field by settings-catalogue id; null if unknown. */
        public Object valueOf(String fieldId) {
            if (fieldId == null) return null;
            return switch (fieldId) {
                case "hide_behind_walls" -> hideBehindWalls;
                case "entity_draw_distance" -> entityDrawDistance;
                case "block_entity_draw_distance" -> blockEntityDrawDistance;
                case "hide_backs" -> hideBacks;
                case "show_rain_and_snow" -> showRainAndSnow;
                case "skip_empty_particles" -> skipEmptyParticles;
                case "skip_fov_effect_when_off" -> skipFovEffectWhenOff;
                default -> null;
            };
        }

        /** Copy with one field replaced from {@code other}; unknown id = this. */
        public ConfigSnapshot withFieldFrom(String fieldId, ConfigSnapshot other) {
            if (other == null || other.valueOf(fieldId) == null) return this;
            return new ConfigSnapshot(
                    fieldId.equals("hide_behind_walls") ? other.hideBehindWalls : hideBehindWalls,
                    fieldId.equals("entity_draw_distance") ? other.entityDrawDistance : entityDrawDistance,
                    fieldId.equals("block_entity_draw_distance") ? other.blockEntityDrawDistance : blockEntityDrawDistance,
                    fieldId.equals("hide_backs") ? other.hideBacks : hideBacks,
                    fieldId.equals("show_rain_and_snow") ? other.showRainAndSnow : showRainAndSnow,
                    fieldId.equals("skip_empty_particles") ? other.skipEmptyParticles : skipEmptyParticles,
                    fieldId.equals("skip_fov_effect_when_off") ? other.skipFovEffectWhenOff : skipFovEffectWhenOff);
        }

        private static boolean parseBool(String v) {
            if ("true".equals(v)) return true;
            if ("false".equals(v)) return false;
            throw new IllegalArgumentException("bad boolean: " + v);
        }
    }

    /**
     * The preset a staged pick actually applies. Balanced is the adaptive
     * goal: it resolves to the analysis recommendation (Fastest / Balanced /
     * Best Video), never silently to literal Balanced values. Fastest and
     * Best Video apply exactly as named. A missing recommendation falls
     * back to literal Balanced.
     */
    public static PresetLogic.Preset resolveEffectivePreset(
            PresetLogic.Preset requested, PresetLogic.Preset balancedRecommendation) {
        if (requested == null) return PresetLogic.Preset.BALANCED;
        if (requested != PresetLogic.Preset.BALANCED) return requested;
        return balancedRecommendation == null
                ? PresetLogic.Preset.BALANCED : balancedRecommendation;
    }

    /** How long a staged diff stays confirmable (ms). */
    public static final long STAGED_TTL_MS = 120_000L;

    /** True when a diff staged at {@code stagedAtMs} may no longer confirm. */
    public static boolean stagedExpired(long stagedAtMs, long nowMs) {
        return stagedAtMs <= 0 || nowMs < stagedAtMs
                || nowMs - stagedAtMs > STAGED_TTL_MS;
    }

    /**
     * Undo plan restricted to fields the apply actually changed. A field
     * whose current value no longer equals the applied value was changed
     * manually after the apply and is skipped (never clobbered); the rest
     * restore to their pre-apply values.
     */
    public record UndoPlan(java.util.List<String> restoreFieldIds, java.util.List<String> skippedFieldIds) {}

    public static UndoPlan undoPlan(java.util.List<String> appliedFieldIds,
                                    ConfigSnapshot appliedTarget,
                                    ConfigSnapshot current) {
        java.util.List<String> restore = new java.util.ArrayList<>();
        java.util.List<String> skipped = new java.util.ArrayList<>();
        if (appliedFieldIds != null && appliedTarget != null && current != null) {
            for (String fieldId : appliedFieldIds) {
                Object applied = appliedTarget.valueOf(fieldId);
                if (applied != null && applied.equals(current.valueOf(fieldId))) {
                    restore.add(fieldId);
                } else if (applied != null) {
                    skipped.add(fieldId);
                }
            }
        }
        return new UndoPlan(java.util.List.copyOf(restore), java.util.List.copyOf(skipped));
    }

    /** Snapshot a preset would produce for the VEXOR-owned fields. */
    public static ConfigSnapshot snapshotFor(PresetLogic.Preset preset) {
        PresetLogic.Values v = PresetLogic.valuesFor(preset);
        return new ConfigSnapshot(v.hideEntitiesBehindWalls(),
                v.entityDrawDistanceBlocks(), v.blockEntityDrawDistanceBlocks(),
                v.hideBacksOfPaintingsAndItemFrames(), v.showRainAndSnow(),
                v.skipEmptyParticles(), v.skipFovEffectWhenOff());
    }

    /** One field change in a confirmation diff. */
    public record Change(String fieldId, String label, String before, String after) {
        public String line() {
            return label + ": " + before + " -> " + after;
        }
    }

    /** Confirmation diff: only fields that would actually change. */
    public static java.util.List<Change> diff(ConfigSnapshot current, ConfigSnapshot target) {
        java.util.List<Change> out = new java.util.ArrayList<>();
        if (current == null || target == null) return out;
        if (current.hideBehindWalls() != target.hideBehindWalls())
            out.add(new Change("hide_behind_walls", "Hide mobs behind walls",
                    onOff(current.hideBehindWalls()), onOff(target.hideBehindWalls())));
        if (current.entityDrawDistance() != target.entityDrawDistance())
            out.add(new Change("entity_draw_distance", "Mob draw distance",
                    dist(current.entityDrawDistance()), dist(target.entityDrawDistance())));
        if (current.blockEntityDrawDistance() != target.blockEntityDrawDistance())
            out.add(new Change("block_entity_draw_distance", "Block entity draw distance",
                    dist(current.blockEntityDrawDistance()), dist(target.blockEntityDrawDistance())));
        if (current.hideBacks() != target.hideBacks())
            out.add(new Change("hide_backs", "Hide painting / frame backs",
                    onOff(current.hideBacks()), onOff(target.hideBacks())));
        if (current.showRainAndSnow() != target.showRainAndSnow())
            out.add(new Change("show_rain_and_snow", "Show rain and snow",
                    onOff(current.showRainAndSnow()), onOff(target.showRainAndSnow())));
        if (current.skipEmptyParticles() != target.skipEmptyParticles())
            out.add(new Change("skip_empty_particles", "Skip empty particles",
                    onOff(current.skipEmptyParticles()), onOff(target.skipEmptyParticles())));
        if (current.skipFovEffectWhenOff() != target.skipFovEffectWhenOff())
            out.add(new Change("skip_fov_effect_when_off", "Skip FOV maths when off",
                    onOff(current.skipFovEffectWhenOff()), onOff(target.skipFovEffectWhenOff())));
        return java.util.List.copyOf(out);
    }

    private static String onOff(boolean b) { return b ? "on" : "off"; }
    private static String dist(int blocks) { return blocks <= 0 ? "no limit" : blocks + " blocks"; }
}
