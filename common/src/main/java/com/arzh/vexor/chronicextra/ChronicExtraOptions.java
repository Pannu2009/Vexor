package com.arzh.vexor.chronicextra;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.FileReader;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;

/** ChronicExtra own options. Same file/field names as the old vexor-options.json. */
public class ChronicExtraOptions {
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .setPrettyPrinting().excludeFieldsWithModifiers(Modifier.PRIVATE).create();
    private static ChronicExtraOptions instance;

    public QualitySettings quality = new QualitySettings();
    public PerformanceSettings performance = new PerformanceSettings();
    public OverlaySettings overlay = new OverlaySettings();
    public ExtraSettings extra = new ExtraSettings();
    public ChronicXSettings chronicx = new ChronicXSettings();
    public MemorySettings memory = new MemorySettings();
    public CompatibilitySettings compatibility = new CompatibilitySettings();
    public DiagnosticsSettings diagnostics = new DiagnosticsSettings();

    public static synchronized ChronicExtraOptions get() {
        if (instance == null) instance = load();
        return instance;
    }
    public static ChronicExtraOptions defaults() { return new ChronicExtraOptions(); }
    private static Path path() { return Path.of("config", "vexor-options.json"); }

    public static ChronicExtraOptions load() {
        ChronicExtraOptions cfg = null;
        try {
            if (Files.exists(path())) {
                try (FileReader r = new FileReader(path().toFile())) {
                    cfg = GSON.fromJson(r, ChronicExtraOptions.class);
                }
            }
        } catch (Throwable ignored) { cfg = null; }
        if (cfg == null) cfg = new ChronicExtraOptions();
        cfg.sanitize();
        return cfg;
    }
    public void save() {
        sanitize();
        try {
            Files.createDirectories(path().getParent());
            Path tmp = path().resolveSibling("vexor-options.json.tmp");
            Files.writeString(tmp, GSON.toJson(this));
            try { Files.move(tmp, path(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            catch (Throwable e) { Files.move(tmp, path(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
        } catch (Throwable ignored) { }
    }
    public void sanitize() {
        if (quality == null) quality = new QualitySettings();
        if (performance == null) performance = new PerformanceSettings();
        if (overlay == null) overlay = new OverlaySettings();
        if (extra == null) extra = new ExtraSettings();
        if (chronicx == null) chronicx = new ChronicXSettings();
        if (memory == null) memory = new MemorySettings();
        if (compatibility == null) compatibility = new CompatibilitySettings();
        if (diagnostics == null) diagnostics = new DiagnosticsSettings();
        if (quality.leavesQuality == null) quality.leavesQuality = LeavesQuality.DEFAULT;
        if (overlay.corner == null) overlay.corner = OverlaySettings.Corner.TOP_RIGHT;
        performance.entityRenderDistance = clamp(performance.entityRenderDistance, 0, 256);
        overlay.scalePercent = clamp(overlay.scalePercent, 50, 200);
        chronicx.workerThreads = clamp(chronicx.workerThreads, 0, 8);
        chronicx.uploadBudgetMs = clamp(chronicx.uploadBudgetMs, 1, 16);
        chronicx.snapshotBudgetMs = clamp(chronicx.snapshotBudgetMs, 1, 8);
        if (chronicx.mode == null) chronicx.mode = "suppress";
        chronicx.mode = switch (chronicx.mode.toLowerCase(java.util.Locale.ROOT)) {
            case "off", "observe", "suppress" -> chronicx.mode.toLowerCase(java.util.Locale.ROOT);
            default -> "suppress";
        };
        memory.heapBudgetMb = clamp(memory.heapBudgetMb, 0, 65536);
        memory.derivedCacheMb = clamp(memory.derivedCacheMb, 4, 256);
        if (memory.brainAggressiveness == null) memory.brainAggressiveness = "BALANCED";
        memory.brainAggressiveness = switch (memory.brainAggressiveness.toUpperCase(java.util.Locale.ROOT)) {
            case "GENTLE", "BALANCED", "SURVIVAL" -> memory.brainAggressiveness.toUpperCase(java.util.Locale.ROOT);
            default -> "BALANCED";
        };
    }

    // ---- Safe mode / effective values -------------------------------------
    // Safe mode is the user panic switch (Compatibility section): vanilla
    // terrain rendering, one meshing worker, ChronicBrain observe-only.
    // It never rewrites the stored per-feature settings, so turning it off
    // restores exactly what was configured. Precedence for the renderer
    // mode: -Dvexor.chronicx.mode (dev override) > safe mode > stored mode.
    // All three take effect at startup; the screen labels them as such.
    public boolean safeMode() { return compatibility != null && compatibility.safeMode; }
    public String effectiveChronicXMode() { return safeMode() ? "off" : chronicx.mode; }
    /** 0 = auto. Safe mode forces a single worker. */
    public int effectiveWorkerThreads() { return safeMode() ? 1 : chronicx.workerThreads; }
    public boolean effectiveBrainObserveOnly() { return safeMode() || memory.brainObserveOnly; }

    private static int clamp(int v,int lo,int hi){ return Math.max(lo,Math.min(hi,v)); }

    public enum LeavesQuality { DEFAULT, FANCY, FAST;
        public boolean isFancy(net.minecraft.client.GraphicsStatus m){
            return switch(this){ case FANCY->true; case FAST->false;
                case DEFAULT-> m==net.minecraft.client.GraphicsStatus.FANCY
                        || m==net.minecraft.client.GraphicsStatus.FABULOUS; };
        }
    }
    public static class QualitySettings {
        public LeavesQuality leavesQuality = LeavesQuality.DEFAULT;
        public boolean enableVignette = true;
    }
    public static class PerformanceSettings {
        public boolean disableSpawnChunks = false;
        public int entityRenderDistance = 80;
    }
    public static class ExtraSettings {
        public boolean hideToasts = false;
        public boolean weatherRender = true;
    }
    public static class ChronicXSettings {
        public String mode = "suppress";
        public int workerThreads = 0;
        public int uploadBudgetMs = 4;
        public int snapshotBudgetMs = 2;
    }
    /** Memory section: ChronicBrain + cache budgets. Defaults match
     *  BrainConfig.defaults() (enabled, observe-only, balanced, auto heap)
     *  and the suite's 32 MiB derived cache, so an old config file that
     *  lacks this section behaves exactly as before. */
    public static class MemorySettings {
        public boolean brainEnabled = true;
        public boolean brainObserveOnly = true;
        public String brainAggressiveness = "BALANCED";
        public int heapBudgetMb = 0;
        public int derivedCacheMb = 32;
        public boolean diskCacheEnabled = true;
    }
    /** Compatibility section. Loader-level incompatibilities (standalone
     *  Sodium, Iris, ...) are declared in neoforge.mods.toml and cannot be
     *  toggled here; safe mode is the in-game fallback when another mod
     *  interacts badly with the renderer or the brain. */
    public static class CompatibilitySettings {
        public boolean safeMode = false;
    }
    /** Diagnostics section: what the Diagnostics tab and overlay show. */
    public static class DiagnosticsSettings {
        public boolean verbose = false;
    }
    public static class OverlaySettings {
        public boolean enabled = true;
        public Corner corner = Corner.TOP_RIGHT;
        public int scalePercent = 100;
        public boolean showCpu = true;
        public boolean showMemory = true;
        public enum Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT;
            public boolean isRight(){ return this==TOP_RIGHT||this==BOTTOM_RIGHT; }
            public boolean isBottom(){ return this==BOTTOM_LEFT||this==BOTTOM_RIGHT; }
        }
    }
}
