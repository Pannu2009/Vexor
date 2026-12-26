package com.arzh.vexor.client.render.host.terrain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * Lane 2 wiring configuration, read from its own properties file
 * ({@code vexor-terrain.properties} next to {@code vexor.properties}).
 *
 * <p>A separate file is deliberate: {@code host.settings.SettingsStore.save}
 * rewrites {@code vexor.properties} with only the keys it knows, so any
 * lane key stored there would be silently wiped the next time the user
 * applies settings in the screen. This file is hand-edited only; nothing
 * in the tree writes it.
 *
 * <p>Load is forgiving and never throws: a missing file, a malformed
 * value or an unknown key all fall back to the defaults below. Every
 * default is the safe one — observation mode, atlas UVs required, no
 * uploads while observing.
 *
 * <pre>
 * # vexor-terrain.properties (all keys optional)
 * terrain.mode=observation            # or draw-attempt
 * terrain.atlas=require-atlas         # or allow-unit-uv-debug
 * terrain.observeUpload=false
 * terrain.maxRadiusSections=8
 * terrain.snapshotsPerFrame=4
 * terrain.installsPerFrame=8
 * terrain.dirtyPollPerFrame=2
 * terrain.workerThreads=0             # 0 = derive, clamped 1..4
 * terrain.queueCapacity=256
 * terrain.arenaMiB=64
 * terrain.vaultMiB=256
 * terrain.failureBackoffFrames=60
 * </pre>
 */
public final class TerrainWiringConfig {

    public TerrainMode mode = TerrainMode.OBSERVATION;
    public AtlasGate.Policy atlasPolicy = AtlasGate.Policy.REQUIRE_ATLAS_UV;
    /** Upload meshes to the arena while observing (still never draws). */
    public boolean observeUpload = false;
    /** Hard cap on sight radius, whatever the render-distance setting says. */
    public int maxRadiusSections = 8;
    /** Snapshots taken on the render thread per frame (each is 18^3 cells). */
    public int snapshotsPerFrame = 4;
    /** Worker outcomes installed (vault/arena/upload) per frame. */
    public int installsPerFrame = 8;
    /** Resident sections fingerprint-polled per frame; 0 disables polling. */
    public int dirtyPollPerFrame = 2;
    /** Meshing workers; 0 derives from CPU count, clamped to 1..4. */
    public int workerThreads = 0;
    public int queueCapacity = 256;
    public int arenaMiB = 64;
    public int vaultMiB = 256;
    /** Frames a failed section waits before it may be retried. */
    public int failureBackoffFrames = 60;

    public TerrainWiringConfig() {
    }

    /** Load from {@code file}; missing/malformed input yields defaults. */
    public static TerrainWiringConfig load(Path file) {
        TerrainWiringConfig config = new TerrainWiringConfig();
        if (file == null || !Files.isRegularFile(file)) {
            return config;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        } catch (IOException | IllegalArgumentException unreadable) {
            return config;
        }
        config.mode = TerrainMode.parse(props.getProperty("terrain.mode"));
        config.atlasPolicy = AtlasGate.Policy.parse(props.getProperty("terrain.atlas"));
        config.observeUpload = bool(props, "terrain.observeUpload", config.observeUpload);
        config.maxRadiusSections = integer(props, "terrain.maxRadiusSections", config.maxRadiusSections);
        config.snapshotsPerFrame = integer(props, "terrain.snapshotsPerFrame", config.snapshotsPerFrame);
        config.installsPerFrame = integer(props, "terrain.installsPerFrame", config.installsPerFrame);
        config.dirtyPollPerFrame = integer(props, "terrain.dirtyPollPerFrame", config.dirtyPollPerFrame);
        config.workerThreads = integer(props, "terrain.workerThreads", config.workerThreads);
        config.queueCapacity = integer(props, "terrain.queueCapacity", config.queueCapacity);
        config.arenaMiB = integer(props, "terrain.arenaMiB", config.arenaMiB);
        config.vaultMiB = integer(props, "terrain.vaultMiB", config.vaultMiB);
        config.failureBackoffFrames = integer(props, "terrain.failureBackoffFrames", config.failureBackoffFrames);
        config.sanitise();
        return config;
    }

    /** Clamp every field into a sane range. Safe to call repeatedly. */
    public void sanitise() {
        if (mode == null) {
            mode = TerrainMode.OBSERVATION;
        }
        if (atlasPolicy == null) {
            atlasPolicy = AtlasGate.Policy.REQUIRE_ATLAS_UV;
        }
        maxRadiusSections = clamp(maxRadiusSections, 1, 32);
        snapshotsPerFrame = clamp(snapshotsPerFrame, 0, 64);
        installsPerFrame = clamp(installsPerFrame, 1, 256);
        dirtyPollPerFrame = clamp(dirtyPollPerFrame, 0, 64);
        workerThreads = clamp(workerThreads, 0, 16);
        queueCapacity = clamp(queueCapacity, 16, 8192);
        arenaMiB = clamp(arenaMiB, 4, 512);
        vaultMiB = clamp(vaultMiB, 16, 2048);
        failureBackoffFrames = clamp(failureBackoffFrames, 0, 36000);
    }

    /** Arena size in bytes; power of two, as ArenaAllocator requires. */
    public int arenaBytes() {
        return arenaMiB * 1024 * 1024;
    }

    public long vaultBytes() {
        return (long) vaultMiB * 1024 * 1024;
    }

    /** Effective worker count (never 0). */
    public int resolvedWorkerThreads() {
        if (workerThreads > 0) {
            return workerThreads;
        }
        int processors = Runtime.getRuntime().availableProcessors();
        return Math.max(1, Math.min(4, processors - 2));
    }

    private static boolean bool(Properties props, String key, boolean fallback) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.equals("true")) {
            return true;
        }
        if (value.equals("false")) {
            return false;
        }
        return fallback;
    }

    private static int integer(Properties props, String key, int fallback) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException malformed) {
            return fallback;
        }
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }
}
