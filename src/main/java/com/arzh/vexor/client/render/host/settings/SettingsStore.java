package com.arzh.vexor.client.render.host.settings;

import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Persistence for {@link UnifiedSettings} as a {@link Properties} file.
 *
 * <p>Load is forgiving by design, because the file is user-editable and
 * may outlive several schema versions: a missing file yields defaults,
 * unknown keys are preserved verbatim in
 * {@link UnifiedSettings#unknownKeys} (so a newer build's settings
 * survive a downgrade — the one behaviour worth keeping from the old
 * host ConfigStore), a malformed value falls back to that field's
 * default without discarding the rest of the file, and every numeric
 * value is clamped by {@link UnifiedSettings#sanitise()}. Enum values are
 * matched case-insensitively. {@link #loadOrDefault} never throws, for
 * call sites that must start the game even with a broken config.
 *
 * <p>Save is atomic-ish: the new content is written to a temp file in the
 * same directory, then moved over the target ({@code ATOMIC_MOVE} where
 * the filesystem supports it, plain replace otherwise), so a crash
 * mid-save leaves either the old file or the new one, never a torn one.
 * Parent directories are created as needed.
 *
 * <p>Keys are flat and named after the schema fields, plus a {@code
 * version} marker for future migrations (written as 2 since lane 1 added
 * gates/extras/tick-skip keys; version-1 files load with defaults for
 * the new keys, which keeps every gameplay throttle off). Feature gates
 * persist as {@code gate.<area-id>=true|false}; only gates that differ
 * from their default are written, so a fresh config stays short and a
 * future default change is not masked by stale explicit values. If
 * {@code sightVisitCap} is absent or malformed it is derived from the
 * loaded render distance; an explicit cap in the file wins over the
 * derivation.
 */
public final class SettingsStore {

    static final int FORMAT_VERSION = 2;

    private SettingsStore() {}

    /** Load settings from {@code file}; missing file means defaults. */
    public static UnifiedSettings load(Path file) throws IOException {
        UnifiedSettings settings = new UnifiedSettings();
        if (file == null || !Files.isRegularFile(file)) {
            return settings;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        }
        apply(props, settings);
        return settings;
    }

    /** Like {@link #load} but never throws: any failure yields defaults. */
    public static UnifiedSettings loadOrDefault(Path file) {
        try {
            return load(file);
        } catch (IOException | RuntimeException failure) {
            return new UnifiedSettings();
        }
    }

    /** Save settings to {@code file}, creating parent directories. */
    public static void save(Path file, UnifiedSettings settings) throws IOException {
        UnifiedSettings clean = copyOf(settings);
        clean.sanitise();

        Properties props = new SortedProperties();
        props.setProperty("version", Integer.toString(FORMAT_VERSION));
        props.setProperty("enabled", Boolean.toString(clean.enabled));
        props.setProperty("renderDistanceSections", Integer.toString(clean.renderDistanceSections));
        props.setProperty("sightVisitCap", Integer.toString(clean.sightVisitCap));
        props.setProperty("bakeThreads", Integer.toString(clean.bakeThreads));
        props.setProperty("smoothLighting", Boolean.toString(clean.smoothLighting));
        props.setProperty("resortTranslucent", Boolean.toString(clean.resortTranslucent));
        props.setProperty("perfOverlay", Boolean.toString(clean.perfOverlay));
        props.setProperty("simulationDistance", Integer.toString(clean.simulationDistance));
        props.setProperty("biomeBlend", Integer.toString(clean.biomeBlend));
        props.setProperty("clouds", clean.clouds.name());
        props.setProperty("fancyLeaves", Boolean.toString(clean.fancyLeaves));
        props.setProperty("entityShadows", Boolean.toString(clean.entityShadows));
        props.setProperty("mipmapLevels", Integer.toString(clean.mipmapLevels));
        props.setProperty("particles", clean.particles.name());
        props.setProperty("weatherEffects", Boolean.toString(clean.weatherEffects));
        props.setProperty("vignette", Boolean.toString(clean.vignette));
        props.setProperty("frameCap", Integer.toString(clean.frameCap));
        props.setProperty("vsync", Boolean.toString(clean.vsync));
        props.setProperty("occlusionCulling", Boolean.toString(clean.occlusionCulling));
        props.setProperty("guiScale", Integer.toString(clean.guiScale));
        props.setProperty("preset", clean.preset.name());
        props.setProperty("presetModified", Boolean.toString(clean.presetModified));
        props.setProperty("extrasEnabled", Boolean.toString(clean.extrasEnabled));
        props.setProperty("entityDistanceCapBlocks",
                Double.toString(clean.entityDistanceCapBlocks));
        props.setProperty("particleCapPerFrame",
                Integer.toString(clean.particleCapPerFrame));
        props.setProperty("particleDensityPercent",
                Integer.toString(clean.particleDensityPercent));
        props.setProperty("toastConcurrencyCap",
                Integer.toString(clean.toastConcurrencyCap));
        props.setProperty("toastCoalesceMillis",
                Long.toString(clean.toastCoalesceMillis));
        props.setProperty("weatherDensityLevel",
                Integer.toString(clean.weatherDensityLevel));
        props.setProperty("skipNearRadiusBlocks",
                Double.toString(clean.skipNearRadiusBlocks));
        props.setProperty("skipRenderRadiusBlocks",
                Double.toString(clean.skipRenderRadiusBlocks));
        props.setProperty("skipHurtWindowTicks",
                Long.toString(clean.skipHurtWindowTicks));
        props.setProperty("skipRunBudgetPerTick",
                Integer.toString(clean.skipRunBudgetPerTick));
        for (FeatureArea area : FeatureArea.values()) {
            if (clean.gate(area) != area.defaultEnabled()) {
                props.setProperty("gate." + area.id(),
                        Boolean.toString(clean.gate(area)));
            }
        }
        for (Map.Entry<String, String> unknown : clean.unknownKeys.entrySet()) {
            // Known keys always win; an unknown entry can only collide if
            // it was preserved from a file this build now understands.
            props.putIfAbsent(unknown.getKey(), unknown.getValue());
        }

        Path absolute = file.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = Files.createTempFile(parent, absolute.getFileName().toString(), ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) {
                props.store(out, "VEXOR settings");
            }
            try {
                Files.move(temp, absolute,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void apply(Properties props, UnifiedSettings s) {
        s.enabled = bool(props, "enabled", s.enabled);
        s.renderDistanceSections = integer(props, "renderDistanceSections", s.renderDistanceSections);
        // Explicit cap wins; absent/malformed cap derives from the radius.
        Integer cap = integerOrNull(props, "sightVisitCap");
        s.sightVisitCap = cap != null
                ? cap
                : UnifiedSettings.derivedSightVisitCap(s.renderDistanceSections);
        s.bakeThreads = integer(props, "bakeThreads", s.bakeThreads);
        s.smoothLighting = bool(props, "smoothLighting", s.smoothLighting);
        s.resortTranslucent = bool(props, "resortTranslucent", s.resortTranslucent);
        s.perfOverlay = bool(props, "perfOverlay", s.perfOverlay);
        s.simulationDistance = integer(props, "simulationDistance", s.simulationDistance);
        s.biomeBlend = integer(props, "biomeBlend", s.biomeBlend);
        s.clouds = enumeration(props, "clouds", UnifiedSettings.Clouds.class, s.clouds);
        s.fancyLeaves = bool(props, "fancyLeaves", s.fancyLeaves);
        s.entityShadows = bool(props, "entityShadows", s.entityShadows);
        s.mipmapLevels = integer(props, "mipmapLevels", s.mipmapLevels);
        s.particles = enumeration(props, "particles", UnifiedSettings.Particles.class, s.particles);
        s.weatherEffects = bool(props, "weatherEffects", s.weatherEffects);
        s.vignette = bool(props, "vignette", s.vignette);
        s.frameCap = integer(props, "frameCap", s.frameCap);
        s.vsync = bool(props, "vsync", s.vsync);
        s.occlusionCulling = bool(props, "occlusionCulling", s.occlusionCulling);
        s.guiScale = integer(props, "guiScale", s.guiScale);
        s.preset = enumeration(props, "preset", QualityPreset.class, s.preset);
        s.presetModified = bool(props, "presetModified", s.presetModified);
        s.extrasEnabled = bool(props, "extrasEnabled", s.extrasEnabled);
        s.entityDistanceCapBlocks = decimal(props, "entityDistanceCapBlocks",
                s.entityDistanceCapBlocks);
        s.particleCapPerFrame = integer(props, "particleCapPerFrame",
                s.particleCapPerFrame);
        s.particleDensityPercent = integer(props, "particleDensityPercent",
                s.particleDensityPercent);
        s.toastConcurrencyCap = integer(props, "toastConcurrencyCap",
                s.toastConcurrencyCap);
        s.toastCoalesceMillis = longValue(props, "toastCoalesceMillis",
                s.toastCoalesceMillis);
        s.weatherDensityLevel = integer(props, "weatherDensityLevel",
                s.weatherDensityLevel);
        s.skipNearRadiusBlocks = decimal(props, "skipNearRadiusBlocks",
                s.skipNearRadiusBlocks);
        s.skipRenderRadiusBlocks = decimal(props, "skipRenderRadiusBlocks",
                s.skipRenderRadiusBlocks);
        s.skipHurtWindowTicks = longValue(props, "skipHurtWindowTicks",
                s.skipHurtWindowTicks);
        s.skipRunBudgetPerTick = integer(props, "skipRunBudgetPerTick",
                s.skipRunBudgetPerTick);
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("gate.")) {
                FeatureArea area = FeatureArea.byId(key.substring("gate.".length()));
                if (area != null) {
                    // Explicit line in the file is the user's opt-in/out;
                    // a malformed value keeps the area's default.
                    s.setGate(area, bool(props, key, area.defaultEnabled()));
                } else {
                    s.unknownKeys.put(key, props.getProperty(key));
                }
            } else if (!KNOWN_KEYS.contains(key)) {
                s.unknownKeys.put(key, props.getProperty(key));
            }
        }
        s.sanitise();
        s.refreshPresetLabel();
    }

    private static final java.util.Set<String> KNOWN_KEYS = java.util.Set.of(
            "version", "enabled", "renderDistanceSections", "sightVisitCap",
            "bakeThreads", "smoothLighting", "resortTranslucent", "perfOverlay",
            "simulationDistance", "biomeBlend", "clouds", "fancyLeaves",
            "entityShadows", "mipmapLevels", "particles", "weatherEffects",
            "vignette", "frameCap", "vsync", "occlusionCulling", "guiScale",
            "preset", "presetModified", "extrasEnabled",
            "entityDistanceCapBlocks", "particleCapPerFrame",
            "particleDensityPercent", "toastConcurrencyCap",
            "toastCoalesceMillis", "weatherDensityLevel",
            "skipNearRadiusBlocks", "skipRenderRadiusBlocks",
            "skipHurtWindowTicks", "skipRunBudgetPerTick");

    private static double decimal(Properties props, String key, double fallback) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            double value = Double.parseDouble(raw.trim());
            return Double.isNaN(value) ? fallback : value;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long longValue(Properties props, String key, long fallback) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean bool(Properties props, String key, boolean fallback) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        String value = raw.trim();
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        return fallback;
    }

    private static int integer(Properties props, String key, int fallback) {
        Integer value = integerOrNull(props, key);
        return value != null ? value : fallback;
    }

    private static Integer integerOrNull(Properties props, String key) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static <E extends Enum<E>> E enumeration(
            Properties props, String key, Class<E> type, E fallback) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static UnifiedSettings copyOf(UnifiedSettings s) {
        UnifiedSettings copy = new UnifiedSettings();
        copy.enabled = s.enabled;
        copy.renderDistanceSections = s.renderDistanceSections;
        copy.sightVisitCap = s.sightVisitCap;
        copy.bakeThreads = s.bakeThreads;
        copy.smoothLighting = s.smoothLighting;
        copy.resortTranslucent = s.resortTranslucent;
        copy.perfOverlay = s.perfOverlay;
        copy.simulationDistance = s.simulationDistance;
        copy.biomeBlend = s.biomeBlend;
        copy.clouds = s.clouds;
        copy.fancyLeaves = s.fancyLeaves;
        copy.entityShadows = s.entityShadows;
        copy.mipmapLevels = s.mipmapLevels;
        copy.particles = s.particles;
        copy.weatherEffects = s.weatherEffects;
        copy.vignette = s.vignette;
        copy.frameCap = s.frameCap;
        copy.vsync = s.vsync;
        copy.occlusionCulling = s.occlusionCulling;
        copy.guiScale = s.guiScale;
        copy.preset = s.preset;
        copy.presetModified = s.presetModified;
        copy.extrasEnabled = s.extrasEnabled;
        copy.entityDistanceCapBlocks = s.entityDistanceCapBlocks;
        copy.particleCapPerFrame = s.particleCapPerFrame;
        copy.particleDensityPercent = s.particleDensityPercent;
        copy.toastConcurrencyCap = s.toastConcurrencyCap;
        copy.toastCoalesceMillis = s.toastCoalesceMillis;
        copy.weatherDensityLevel = s.weatherDensityLevel;
        copy.skipNearRadiusBlocks = s.skipNearRadiusBlocks;
        copy.skipRenderRadiusBlocks = s.skipRenderRadiusBlocks;
        copy.skipHurtWindowTicks = s.skipHurtWindowTicks;
        copy.skipRunBudgetPerTick = s.skipRunBudgetPerTick;
        for (FeatureArea area : FeatureArea.values()) {
            copy.setGate(area, s.gate(area));
        }
        copy.unknownKeys.putAll(s.unknownKeys);
        return copy;
    }

    /**
     * Properties whose stored form is sorted by key, so the file diffs
     * cleanly when a user hand-edits or versions it. {@code store} walks
     * {@code entrySet()}, so returning a sorted snapshot is enough.
     */
    private static final class SortedProperties extends Properties {
        @Override
        public synchronized Set<Map.Entry<Object, Object>> entrySet() {
            List<Map.Entry<Object, Object>> entries = new ArrayList<>(super.entrySet());
            entries.sort((a, b) -> String.valueOf(a.getKey())
                    .compareTo(String.valueOf(b.getKey())));
            return new java.util.LinkedHashSet<>(entries);
        }
    }
}
