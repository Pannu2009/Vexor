/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic, explainable per-mod impact scoring.
 * Same input always yields the same score and the same ordered reasons,
 * so the UI can show <em>why</em> a mod rated heavy instead of a bare number.
 */
public final class RatingEngine {

    private static final Map<ModCategory, Integer> CATEGORY_BASE = Map.of(
            ModCategory.RENDERING, 28,
            ModCategory.WORLDGEN, 26,
            ModCategory.ENTITY, 24,
            ModCategory.TICK, 22,
            ModCategory.CONTENT, 16,
            ModCategory.UNKNOWN, 12,
            ModCategory.NETWORK, 10,
            ModCategory.UI, 8,
            ModCategory.AUDIO, 8,
            ModCategory.LIBRARY, 4);

    /**
     * Tag weights for known-expensive behaviours. Unknown tags cost nothing.
     * Aliases are canonicalised in {@link ModInfo} ("shaders" -&gt; "shader"),
     * so each behaviour appears exactly once here.
     */
    private static final Map<String, Integer> TAG_WEIGHTS = Map.ofEntries(
            Map.entry("shader", 25),
            Map.entry("physics", 15),
            Map.entry("dynamic-lights", 12),
            Map.entry("entity-ai", 12),
            Map.entry("ticking", 10),
            Map.entry("worldgen", 10),
            Map.entry("particles", 8),
            Map.entry("chunk-loading", 8),
            Map.entry("minimap", 4),
            Map.entry("hud", 2));

    /** Total tag contribution is capped so stacked tags cannot dominate alone. */
    static final int TAG_POINTS_CAP = 35;

    public ModRating rate(ModInfo mod) {
        List<String> reasons = new ArrayList<>();
        double score = 0;

        int base = CATEGORY_BASE.getOrDefault(mod.category(), 12);
        score += base;
        if (base >= 22) reasons.add("category " + mod.category() + " is typically expensive (+" + base + ")");

        // Size: log scale so a 200 MB mod is not 200x a 1 MB mod.
        double sizeMb = mod.sizeBytes() / 1_000_000.0;
        double sizePoints = Math.min(20.0, Math.log10(sizeMb + 1.0) * 12.0);
        score += sizePoints;
        if (sizePoints >= 8) reasons.add(String.format(Locale.ROOT, "large file %.1f MB (+%.0f)", sizeMb, sizePoints));

        ModSignals s = mod.signals();
        double classPoints = Math.min(15.0, s.classCount() / 200.0);
        score += classPoints;
        if (classPoints >= 5) reasons.add(s.classCount() + " classes (+" + Math.round(classPoints) + ")");

        double texturePoints = Math.min(12.0, s.textureCount() / 100.0 + s.textureBytes() / 20_000_000.0);
        score += texturePoints;
        if (texturePoints >= 4) reasons.add(s.textureCount() + " textures (+" + Math.round(texturePoints) + ")");

        double modelPoints = Math.min(6.0, s.modelCount() / 200.0);
        score += modelPoints;
        if (modelPoints >= 3) reasons.add(s.modelCount() + " models (+" + Math.round(modelPoints) + ")");

        int mixinPoints = Math.min(8, s.mixinConfigCount() * 2 + (s.hasAccessWidener() ? 2 : 0));
        score += mixinPoints;
        if (mixinPoints >= 4) reasons.add(s.mixinConfigCount() + " mixin config(s) hook core code (+" + mixinPoints + ")");

        // Sorted tag order: reasons are identical on every launch.
        int rawTagPoints = 0;
        for (String tag : mod.tags().stream().sorted().toList()) {
            Integer w = TAG_WEIGHTS.get(tag);
            if (w != null) {
                rawTagPoints += w;
                reasons.add("tag '" + tag + "' (+" + w + ")");
            }
        }
        score += Math.min(TAG_POINTS_CAP, rawTagPoints);
        if (rawTagPoints > TAG_POINTS_CAP) {
            reasons.add("tag points capped at " + TAG_POINTS_CAP + " (raw " + rawTagPoints + ")");
        }

        int depPoints = Math.min(5, mod.dependencies().size());
        score += depPoints;
        if (depPoints >= 4) reasons.add(mod.dependencies().size() + " dependencies (+" + depPoints + ")");

        int finalScore = (int) Math.round(Math.max(0, Math.min(100, score)));
        if (reasons.isEmpty()) reasons.add("no expensive signals found");

        ModRating.Confidence confidence;
        if (s.hasAny() && mod.category() != ModCategory.UNKNOWN) confidence = ModRating.Confidence.HIGH;
        else if (s.hasAny() || mod.category() != ModCategory.UNKNOWN) confidence = ModRating.Confidence.MEDIUM;
        else confidence = ModRating.Confidence.LOW;

        ModRating.Advice advice;
        if (finalScore >= 70) advice = ModRating.Advice.CONSIDER_DISABLING;
        else if (finalScore >= 50) advice = ModRating.Advice.REVIEW;
        else advice = ModRating.Advice.KEEP;
        // Never suggest disabling outright where removal breaks other things:
        // a library breaks its dependents, and removing worldgen/content can
        // damage an existing world. Cap at REVIEW with the reason shown.
        // (Mods other mods depend on are capped again in ModpackScanner,
        // which is the only place that sees the whole pack.)
        if (advice == ModRating.Advice.CONSIDER_DISABLING) {
            switch (mod.category()) {
                case LIBRARY -> {
                    advice = ModRating.Advice.REVIEW;
                    reasons.add("library mod: check dependents before disabling");
                }
                case WORLDGEN, CONTENT -> {
                    advice = ModRating.Advice.REVIEW;
                    reasons.add(mod.category().name().toLowerCase(Locale.ROOT)
                            + " mod: removing it can damage an existing world - back up first");
                }
                default -> { }
            }
        }

        return new ModRating(mod, finalScore, ModRating.Grade.fromScore(finalScore),
                confidence, advice, reasons);
    }
}
