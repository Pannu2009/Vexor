/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Immutable description of one installed mod. Pure data; no loader types. */
public record ModInfo(
        String id,
        String name,
        String version,
        String fileName,
        long sizeBytes,
        ModCategory category,
        Set<String> tags,
        Set<String> dependencies,
        ModSignals signals) {

    public ModInfo {
        id = (id == null || id.isBlank()) ? "unknown" : id.trim().toLowerCase(Locale.ROOT);
        name = (name == null || name.isBlank()) ? id : name.trim();
        version = version == null ? "" : version.trim();
        fileName = fileName == null ? "" : fileName.trim();
        sizeBytes = Math.max(0, sizeBytes);
        category = category == null ? ModCategory.UNKNOWN : category;
        tags = normalize(tags, true);
        dependencies = normalize(dependencies, false);
        signals = signals == null ? ModSignals.empty() : signals;
    }

    /**
     * Lower-cases, de-duplicates and sorts, so iteration order is the same on
     * every JVM launch (Set.copyOf has unspecified order). Tag aliases are
     * canonicalised ("shaders" -&gt; "shader") so one behaviour cannot be
     * counted twice under two spellings; dependency ids are never rewritten.
     */
    private static Set<String> normalize(Set<String> in, boolean canonicaliseTags) {
        if (in == null || in.isEmpty()) return Set.of();
        Set<String> out = new TreeSet<>();
        for (String s : in) {
            if (s == null || s.isBlank()) continue;
            String v = s.trim().toLowerCase(Locale.ROOT);
            if (canonicaliseTags && v.equals("shaders")) v = "shader";
            out.add(v);
        }
        return Collections.unmodifiableSet(out);
    }

    public static ModInfo of(String id, ModCategory category, long sizeBytes) {
        return new ModInfo(id, id, "", id + ".jar", sizeBytes, category, Set.of(), Set.of(), ModSignals.empty());
    }

    public ModInfo withTags(Set<String> newTags) {
        return new ModInfo(id, name, version, fileName, sizeBytes, category, newTags, dependencies, signals);
    }

    public ModInfo withSignals(ModSignals newSignals) {
        return new ModInfo(id, name, version, fileName, sizeBytes, category, tags, dependencies, newSignals);
    }
}
