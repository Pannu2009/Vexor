/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Scans a modpack two ways:
 * <ul>
 *   <li>{@link #scan(Collection)} — from already-known {@link ModInfo} data
 *       (the integration layer supplies this from the loader's mod list).</li>
 *   <li>{@link #scanDirectory(Path)} — from a folder of {@code .jar} files,
 *       reading only archive entry names/sizes. Mod code is never loaded,
 *       executed, or extracted.</li>
 * </ul>
 * Fully local and read-only.
 */
public final class ModpackScanner {

    private final RatingEngine ratingEngine;

    public ModpackScanner() { this(new RatingEngine()); }
    public ModpackScanner(RatingEngine ratingEngine) { this.ratingEngine = ratingEngine; }

    public ScanReport scan(Collection<ModInfo> mods) {
        return scan(mods, List.of());
    }

    ScanReport scan(Collection<ModInfo> mods, List<String> extraWarnings) {
        if (mods == null || mods.isEmpty()) {
            return new ScanReport(List.of(), 0, 0, ModRating.Grade.A, Map.of(), List.of(), extraWarnings);
        }
        // Reverse dependencies: mod id -> ids of mods that depend on it.
        // A heavy mod with dependents must never get "consider disabling"
        // advice, whatever its category. Self-dependencies do not count.
        Map<String, Set<String>> dependents = new TreeMap<>();
        for (ModInfo mod : mods) {
            for (String dep : mod.dependencies()) {
                if (!dep.equals(mod.id())) {
                    dependents.computeIfAbsent(dep, k -> new TreeSet<>()).add(mod.id());
                }
            }
        }

        List<ModRating> ratings = new ArrayList<>();
        EnumMap<ModCategory, Integer> counts = new EnumMap<>(ModCategory.class);
        Map<String, Integer> idCounts = new LinkedHashMap<>();
        long totalSize = 0;
        for (ModInfo mod : mods) {
            ratings.add(capAdviceForDependents(ratingEngine.rate(mod),
                    dependents.getOrDefault(mod.id(), Set.of())));
            counts.merge(mod.category(), 1, Integer::sum);
            idCounts.merge(mod.id(), 1, Integer::sum);
            totalSize += mod.sizeBytes();
        }
        ratings.sort(Comparator.comparingInt(ModRating::score).reversed()
                .thenComparing(r -> r.mod().id()));

        List<String> duplicates = idCounts.entrySet().stream()
                .filter(e -> e.getValue() > 1).map(Map.Entry::getKey).sorted().toList();
        List<String> warnings = new ArrayList<>(extraWarnings);
        for (String dup : duplicates) warnings.add("duplicate mod id '" + dup + "' installed more than once");

        int aggregate = aggregateScore(ratings);
        return new ScanReport(ratings, totalSize, aggregate, ModRating.Grade.fromScore(aggregate),
                counts, duplicates, warnings);
    }

    /**
     * Caps advice at REVIEW when other mods depend on this one: disabling it
     * would break them. The reason names the dependents (sorted, so the
     * output is deterministic) and is added even when advice was already
     * REVIEW/KEEP, so the UI can still explain the constraint.
     */
    private static ModRating capAdviceForDependents(ModRating rating, Set<String> dependents) {
        if (dependents.isEmpty()) return rating;
        List<String> reasons = new ArrayList<>(rating.reasons());
        reasons.add(dependents.size() + " mod(s) depend on this one ("
                + String.join(", ", dependents) + ") - disabling it would break them");
        ModRating.Advice advice = rating.advice() == ModRating.Advice.CONSIDER_DISABLING
                ? ModRating.Advice.REVIEW : rating.advice();
        return new ModRating(rating.mod(), rating.score(), rating.grade(),
                rating.confidence(), advice, reasons);
    }

    /**
     * Pack pressure 0-100, monotonic in adding a mod: adding any mod can
     * never lower it (no dilution by featherweights).
     *
     * <p>Load = sum over mods sorted heaviest-first of score / 2^rank
     * (heaviest counts fully, next half, then a quarter, ...), plus a
     * breadth term min(30, totalScore/100) so a large pack of light mods
     * still registers. Pressure saturates smoothly:
     * {@code 100 * (1 - exp(-load/80))}.
     *
     * <p>Monotonicity: inserting a mod at rank k adds score/2^k and at most
     * halves the contribution of the mods it pushes down, which each score
     * no more than it does, so the weighted sum cannot fall; the breadth
     * term and the saturation curve are likewise non-decreasing.
     */
    static int aggregateScore(List<ModRating> ratingsSortedDesc) {
        if (ratingsSortedDesc.isEmpty()) return 0;
        double weighted = 0;
        double weight = 1.0;
        long totalScore = 0;
        for (ModRating r : ratingsSortedDesc) {
            weighted += r.score() * weight;
            weight *= 0.5;
            totalScore += r.score();
        }
        double load = weighted + Math.min(30.0, totalScore / 100.0);
        double pressure = 100.0 * (1.0 - Math.exp(-load / 80.0));
        return (int) Math.round(Math.max(0, Math.min(100, pressure)));
    }

    /** Scans every {@code .jar} in a directory (non-recursive). Unreadable jars become warnings. */
    public ScanReport scanDirectory(Path modsDir) throws IOException {
        List<Path> jars = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, "*.jar")) {
            for (Path p : stream) if (Files.isRegularFile(p)) jars.add(p);
        }
        jars.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));

        List<ModInfo> mods = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Path jar : jars) {
            try {
                mods.add(readJar(jar));
            } catch (IOException e) {
                warnings.add("could not read " + jar.getFileName() + ": " + e.getMessage());
                mods.add(new ModInfo(stem(jar), stem(jar), "", jar.getFileName().toString(),
                        safeSize(jar), ModCategory.UNKNOWN, Set.of(), Set.of(), ModSignals.empty()));
            }
        }
        return scan(mods, warnings);
    }

    private ModInfo readJar(Path jar) throws IOException {
        int entries = 0, classes = 0, textures = 0, models = 0, sounds = 0, data = 0, mixins = 0;
        long textureBytes = 0;
        boolean accessWidener = false;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            var it = zip.entries();
            while (it.hasMoreElements()) {
                ZipEntry e = it.nextElement();
                if (e.isDirectory()) continue;
                entries++;
                String name = e.getName().toLowerCase(Locale.ROOT);
                if (name.endsWith(".class")) classes++;
                else if (name.endsWith(".png")) { textures++; textureBytes += Math.max(0, e.getSize()); }
                else if (name.endsWith(".ogg")) sounds++;
                else if (name.contains("/models/") && name.endsWith(".json")) models++;
                else if (name.startsWith("data/") && name.endsWith(".json")) data++;
                if (name.endsWith(".mixins.json") || name.contains("mixins.") && name.endsWith(".json")) mixins++;
                if (name.endsWith(".accesswidener") || name.endsWith("accesstransformer.cfg")) accessWidener = true;
            }
        }
        ModSignals signals = ModSignals.builder()
                .entryCount(entries).classCount(classes).textureCount(textures)
                .textureBytes(textureBytes).modelCount(models).soundCount(sounds)
                .dataFileCount(data).mixinConfigCount(mixins)
                .hasAccessWidener(accessWidener).build();
        String fileName = jar.getFileName().toString();
        ModCategory category = inferCategory(fileName);
        return new ModInfo(stem(jar), stem(jar), "", fileName, safeSize(jar),
                category, inferTags(fileName, category), Set.of(), signals);
    }

    private static long safeSize(Path p) {
        try { return Files.size(p); } catch (IOException e) { return 0; }
    }

    /** File stem with a trailing version-ish suffix trimmed: "cool-mod-1.2.3" -> "cool-mod". */
    static String stem(Path jar) {
        String name = jar.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(".jar")) name = name.substring(0, name.length() - 4);
        String trimmed = name.replaceFirst("[-_+ ]v?\\d[\\w.+-]*$", "");
        return trimmed.isBlank() ? name : trimmed;
    }

    // Filename heuristics are a fallback only; the loader-supplied category wins in real integration.
    static ModCategory inferCategory(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        if (containsAny(n, "shader", "render", "graphics", "lighting")) return ModCategory.RENDERING;
        if (containsAny(n, "worldgen", "biome", "terrain", "dimension")) return ModCategory.WORLDGEN;
        if (containsAny(n, "entity", "mob", "creature")) return ModCategory.ENTITY;
        if (containsAny(n, "audio", "sound", "music")) return ModCategory.AUDIO;
        if (containsAny(n, "hud", "gui", "minimap", "interface")) return ModCategory.UI;
        if (containsAny(n, "library", "lib", "core", "api")) return ModCategory.LIBRARY;
        return ModCategory.UNKNOWN;
    }

    /**
     * Filename tags, without self-confirmation: a keyword that already
     * determined the category does not also add its tag, so one substring
     * ("shader" -&gt; RENDERING base 28) cannot stack base + tag (+25) from
     * a single guess. Loader/curated tags are unaffected.
     */
    static Set<String> inferTags(String fileName, ModCategory inferredCategory) {
        String n = fileName.toLowerCase(Locale.ROOT);
        Set<String> tags = new LinkedHashSet<>();
        if (n.contains("shader") && inferredCategory != ModCategory.RENDERING) tags.add("shader");
        if (n.contains("physics")) tags.add("physics");
        if (n.contains("minimap") && inferredCategory != ModCategory.UI) tags.add("minimap");
        if (containsAny(n, "dynamiclight", "dynamic-light", "dynamic_light")) tags.add("dynamic-lights");
        return tags;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) if (haystack.contains(needle)) return true;
        return false;
    }
}
