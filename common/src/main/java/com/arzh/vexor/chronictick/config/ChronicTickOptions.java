package com.arzh.vexor.chronictick.config;

import com.arzh.vexor.chronictick.ChronicTickArea;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable snapshot of ChronicTick's on/off switches.
 *
 * <p>This class is deliberately free of Minecraft, NeoForge, and Mixin types
 * so it can be compiled and tested on its own. The NeoForge config adapter
 * ({@link ChronicTickConfig}) and the early mixin gate both produce snapshots
 * of this type; optimisation code only ever reads a snapshot.
 *
 * <p>Defaults follow spec section 10: the master and per-area switches are
 * gates and default on, while {@code experimentalEnabled} defaults off. An
 * optimisation that has not passed the parity gates must sit behind the
 * experimental switch (or its own default-off switch) until it is proven
 * parity-identical; turning an area on must never silently enable an
 * unproven optimisation.
 */
public record ChronicTickOptions(
        boolean enabled,
        boolean worldEnabled,
        boolean chunkEnabled,
        boolean aiEnabled,
        boolean entityEnabled,
        boolean blockEnabled,
        boolean hopperEnabled,
        boolean shapesEnabled,
        boolean collectionsEnabled,
        boolean allocEnabled,
        boolean experimentalEnabled,
        boolean debugLogging) {

    /** Parity-safe defaults: area gates on, experimental work off. */
    public static ChronicTickOptions defaults() {
        return new Builder().build();
    }

    /**
     * Whether an area's optimisations may run. The master switch gates every
     * area, and hopper work additionally requires the block area, so
     * {@code block.hopper} can be disabled independently but never runs while
     * block work as a whole is off.
     */
    public boolean isAreaEnabled(ChronicTickArea area) {
        if (!enabled || area == null) {
            return false;
        }
        return switch (area) {
            case WORLD -> worldEnabled;
            case CHUNK -> chunkEnabled;
            case AI -> aiEnabled;
            case ENTITY -> entityEnabled;
            case BLOCK -> blockEnabled;
            case HOPPER -> blockEnabled && hopperEnabled;
            case SHAPES -> shapesEnabled;
            case COLLECTIONS -> collectionsEnabled;
            case ALLOC -> allocEnabled;
        };
    }

    public Builder toBuilder() {
        return new Builder()
                .enabled(enabled)
                .worldEnabled(worldEnabled)
                .chunkEnabled(chunkEnabled)
                .aiEnabled(aiEnabled)
                .entityEnabled(entityEnabled)
                .blockEnabled(blockEnabled)
                .hopperEnabled(hopperEnabled)
                .shapesEnabled(shapesEnabled)
                .collectionsEnabled(collectionsEnabled)
                .allocEnabled(allocEnabled)
                .experimentalEnabled(experimentalEnabled)
                .debugLogging(debugLogging);
    }

    /**
     * Builds options from flat boolean entries. Recognised keys are the full
     * config paths ({@code chronictick.enabled},
     * {@code chronictick.world.enabled}, {@code chronictick.block.hopper.enabled},
     * {@code chronictick.experimental.enabled},
     * {@code chronictick.debugLogging}) plus the same paths without the
     * {@code chronictick.} prefix. Unknown keys are ignored and missing keys
     * keep their defaults, so a partial or newer config file never breaks an
     * older build.
     */
    public static ChronicTickOptions fromMap(Map<String, Boolean> values) {
        Builder builder = new Builder();
        if (values == null || values.isEmpty()) {
            return builder.build();
        }
        Map<String, Boolean> normalised = new HashMap<>();
        values.forEach((key, value) -> {
            if (key != null && value != null) {
                normalised.put(key.trim().toLowerCase(Locale.ROOT), value);
            }
        });
        builder.enabled = pick(normalised, builder.enabled,
                "chronictick.enabled", "enabled");
        builder.worldEnabled = pick(normalised, builder.worldEnabled,
                "chronictick.world.enabled", "world.enabled", "world");
        builder.chunkEnabled = pick(normalised, builder.chunkEnabled,
                "chronictick.chunk.enabled", "chunk.enabled", "chunk");
        builder.aiEnabled = pick(normalised, builder.aiEnabled,
                "chronictick.ai.enabled", "ai.enabled", "ai");
        builder.entityEnabled = pick(normalised, builder.entityEnabled,
                "chronictick.entity.enabled", "entity.enabled", "entity");
        builder.blockEnabled = pick(normalised, builder.blockEnabled,
                "chronictick.block.enabled", "block.enabled", "block");
        builder.hopperEnabled = pick(normalised, builder.hopperEnabled,
                "chronictick.block.hopper.enabled", "block.hopper.enabled",
                "block.hopper", "hopper.enabled", "hopper");
        builder.shapesEnabled = pick(normalised, builder.shapesEnabled,
                "chronictick.shapes.enabled", "shapes.enabled", "shapes");
        builder.collectionsEnabled = pick(normalised, builder.collectionsEnabled,
                "chronictick.collections.enabled", "collections.enabled", "collections");
        builder.allocEnabled = pick(normalised, builder.allocEnabled,
                "chronictick.alloc.enabled", "alloc.enabled", "alloc",
                "chronictick.allocation.enabled", "allocation.enabled", "allocation");
        builder.experimentalEnabled = pick(normalised, builder.experimentalEnabled,
                "chronictick.experimental.enabled", "experimental.enabled", "experimental");
        builder.debugLogging = pick(normalised, builder.debugLogging,
                "chronictick.debuglogging", "debuglogging", "debug");
        return builder.build();
    }

    /**
     * Tolerant reader for the small TOML subset our own config file uses:
     * {@code [section]} headers and {@code key = true/false} lines. Anything
     * it does not understand is skipped rather than treated as an error. This
     * exists for the mixin plugin, which runs before NeoForge has loaded the
     * real config; the authoritative parse is NeoForge's own.
     */
    public static ChronicTickOptions parseTomlLines(Iterable<String> lines) {
        Map<String, Boolean> values = new HashMap<>();
        if (lines != null) {
            String section = "";
            for (String rawLine : lines) {
                if (rawLine == null) {
                    continue;
                }
                String line = stripComment(rawLine).trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (line.startsWith("[") && line.endsWith("]")) {
                    section = line.substring(1, line.length() - 1).trim()
                            .toLowerCase(Locale.ROOT);
                    continue;
                }
                int equals = line.indexOf('=');
                if (equals <= 0) {
                    continue;
                }
                String key = line.substring(0, equals).trim()
                        .replace("\"", "").replace("'", "")
                        .toLowerCase(Locale.ROOT);
                String value = line.substring(equals + 1).trim()
                        .toLowerCase(Locale.ROOT);
                if (value.equals("true") || value.equals("false")) {
                    String fullKey = section.isEmpty() ? key : section + "." + key;
                    values.put(fullKey, Boolean.valueOf(value));
                }
            }
        }
        return fromMap(values);
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash >= 0 ? line.substring(0, hash) : line;
    }

    private static boolean pick(Map<String, Boolean> values, boolean fallback,
                                String... keys) {
        for (String key : keys) {
            Boolean value = values.get(key);
            if (value != null) {
                return value;
            }
        }
        return fallback;
    }

    /** Mutable builder; starts from the parity-safe defaults. */
    public static final class Builder {
        private boolean enabled = true;
        private boolean worldEnabled = true;
        private boolean chunkEnabled = true;
        private boolean aiEnabled = true;
        private boolean entityEnabled = true;
        private boolean blockEnabled = true;
        private boolean hopperEnabled = true;
        private boolean shapesEnabled = true;
        private boolean collectionsEnabled = true;
        private boolean allocEnabled = true;
        private boolean experimentalEnabled = false;
        private boolean debugLogging = false;

        public Builder enabled(boolean value) { this.enabled = value; return this; }
        public Builder worldEnabled(boolean value) { this.worldEnabled = value; return this; }
        public Builder chunkEnabled(boolean value) { this.chunkEnabled = value; return this; }
        public Builder aiEnabled(boolean value) { this.aiEnabled = value; return this; }
        public Builder entityEnabled(boolean value) { this.entityEnabled = value; return this; }
        public Builder blockEnabled(boolean value) { this.blockEnabled = value; return this; }
        public Builder hopperEnabled(boolean value) { this.hopperEnabled = value; return this; }
        public Builder shapesEnabled(boolean value) { this.shapesEnabled = value; return this; }
        public Builder collectionsEnabled(boolean value) { this.collectionsEnabled = value; return this; }
        public Builder allocEnabled(boolean value) { this.allocEnabled = value; return this; }
        public Builder experimentalEnabled(boolean value) { this.experimentalEnabled = value; return this; }
        public Builder debugLogging(boolean value) { this.debugLogging = value; return this; }

        public ChronicTickOptions build() {
            return new ChronicTickOptions(
                    enabled, worldEnabled, chunkEnabled, aiEnabled, entityEnabled,
                    blockEnabled, hopperEnabled, shapesEnabled, collectionsEnabled,
                    allocEnabled, experimentalEnabled, debugLogging);
        }
    }
}
