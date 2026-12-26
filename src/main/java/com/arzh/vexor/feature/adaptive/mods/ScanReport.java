/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Result of scanning a whole modpack. Ratings are sorted heaviest-first. */
public record ScanReport(
        List<ModRating> ratings,
        long totalSizeBytes,
        int aggregateScore,
        ModRating.Grade grade,
        Map<ModCategory, Integer> categoryCounts,
        List<String> duplicateIds,
        List<String> warnings) {

    public ScanReport {
        ratings = ratings == null ? List.of() : List.copyOf(ratings);
        totalSizeBytes = Math.max(0, totalSizeBytes);
        aggregateScore = Math.max(0, Math.min(100, aggregateScore));
        grade = grade == null ? ModRating.Grade.fromScore(aggregateScore) : grade;
        EnumMap<ModCategory, Integer> copy = new EnumMap<>(ModCategory.class);
        if (categoryCounts != null) copy.putAll(categoryCounts);
        // EnumMap copy keeps ModCategory declaration order on every launch.
        categoryCounts = Collections.unmodifiableMap(copy);
        duplicateIds = duplicateIds == null ? List.of() : List.copyOf(duplicateIds);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public int totalMods() { return ratings.size(); }

    public List<ModRating> heavyMods() {
        return ratings.stream().filter(r -> r.score() >= 50).toList();
    }

    public long countAdvice(ModRating.Advice advice) {
        return ratings.stream().filter(r -> r.advice() == advice).count();
    }

    public static ScanReport empty() {
        return new ScanReport(List.of(), 0, 0, ModRating.Grade.A, Map.of(), List.of(), List.of());
    }
}
