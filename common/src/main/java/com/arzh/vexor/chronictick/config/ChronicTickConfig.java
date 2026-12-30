package com.arzh.vexor.chronictick.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * NeoForge config definition for ChronicTick, plus the live options snapshot
 * that optimisation code reads.
 *
 * <p>The spec is a {@code COMMON} config (per-instance, not synced from a
 * server): tick optimisations must behave the same on the integrated server
 * and a dedicated server, and a client joining a server must not have its
 * local switches overridden. The file is {@code vexor-chronictick.toml} in
 * the config folder; the mixin plugin reads that same file early, before
 * NeoForge config loading, to decide which mixins to apply.
 *
 * <p>Changing a switch at runtime updates the snapshot, so mixin bodies that
 * check {@link #options()} react immediately. It cannot un-apply a mixin
 * that was already woven in, so turning an area fully off still needs a
 * restart; the config comments say so.
 */
public final class ChronicTickConfig {

    /** Config file name inside the instance config folder. */
    public static final String FILE_NAME = "vexor-chronictick.toml";

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.BooleanValue ENABLED;
    private static final ModConfigSpec.BooleanValue WORLD_ENABLED;
    private static final ModConfigSpec.BooleanValue CHUNK_ENABLED;
    private static final ModConfigSpec.BooleanValue AI_ENABLED;
    private static final ModConfigSpec.BooleanValue ENTITY_ENABLED;
    private static final ModConfigSpec.BooleanValue BLOCK_ENABLED;
    private static final ModConfigSpec.BooleanValue HOPPER_ENABLED;
    private static final ModConfigSpec.BooleanValue SHAPES_ENABLED;
    private static final ModConfigSpec.BooleanValue COLLECTIONS_ENABLED;
    private static final ModConfigSpec.BooleanValue ALLOC_ENABLED;
    private static final ModConfigSpec.BooleanValue EXPERIMENTAL_ENABLED;
    private static final ModConfigSpec.BooleanValue DEBUG_LOGGING;

    /** The built spec handed to NeoForge during mod construction. */
    public static final ModConfigSpec SPEC;

    static {
        BUILDER.comment(
                        "ChronicTick tick optimisations.",
                        "Every optimisation is individually toggleable and defaults to the",
                        "parity-safe setting: observable gameplay must not change.",
                        "Turning an area off fully requires a restart, because mixins are",
                        "applied once when classes load.")
                .push("chronictick");

        ENABLED = BUILDER.comment(
                        "Master switch. False disables every ChronicTick optimisation",
                        "and stops its mixins from being applied on next launch.")
                .define("enabled", true);

        EXPERIMENTAL_ENABLED = BUILDER.comment(
                        "EXPERIMENTAL: optimisations that have not yet proven identical",
                        "observable behaviour to vanilla. Off by default; enable only to",
                        "test, and expect behaviour differences to be reported as bugs.")
                .push("experimental")
                .define("enabled", false);
        BUILDER.pop();

        DEBUG_LOGGING = BUILDER.comment(
                        "Extra ChronicTick log lines for diagnosing config and mixin",
                        "decisions. Off by default; leave off in normal play.")
                .define("debugLogging", false);

        WORLD_ENABLED = areaSwitch("world",
                "World tick scheduling optimisations.");
        CHUNK_ENABLED = areaSwitch("chunk",
                "Chunk access caching and lookup optimisations.");
        AI_ENABLED = areaSwitch("ai",
                "Mob AI, goal, and brain ticking optimisations.");
        ENTITY_ENABLED = areaSwitch("entity",
                "Entity ticking, movement, and query optimisations.");
        SHAPES_ENABLED = areaSwitch("shapes",
                "Collision and voxel-shape query optimisations.");
        COLLECTIONS_ENABLED = areaSwitch("collections",
                "Hot-path collection replacements where toggleable.");
        ALLOC_ENABLED = areaSwitch("alloc",
                "Allocation-reduction optimisations where toggleable.");

        BUILDER.comment("Block entity optimisations.").push("block");
        BLOCK_ENABLED = BUILDER.comment(
                        "Block entity ticking optimisations as a whole.")
                .define("enabled", true);
        HOPPER_ENABLED = BUILDER.comment(
                        "Hopper and item-transfer optimisations. Kept separate so",
                        "hopper logic can be disabled on its own in the field.")
                .push("hopper")
                .define("enabled", true);
        BUILDER.pop(); // hopper
        BUILDER.pop(); // block

        BUILDER.pop(); // chronictick
        SPEC = BUILDER.build();
    }

    private static volatile ChronicTickOptions snapshot = ChronicTickOptions.defaults();

    private ChronicTickConfig() {
    }

    private static ModConfigSpec.BooleanValue areaSwitch(String name, String comment) {
        ModConfigSpec.BooleanValue value = BUILDER.comment(comment)
                .push(name)
                .define("enabled", true);
        BUILDER.pop();
        return value;
    }

    /**
     * Current options. Before NeoForge loads the config file this returns
     * the parity-safe defaults, so early callers always get a usable answer.
     */
    public static ChronicTickOptions options() {
        return snapshot;
    }

    /**
     * Re-reads every value from the loaded config into the snapshot. Called
     * by {@code ChronicTickInit} when NeoForge loads or reloads this config.
     * If the config is not loaded yet, the previous snapshot is kept.
     */
    public static void refresh() {
        if (!SPEC.isLoaded()) {
            return;
        }
        snapshot = new ChronicTickOptions.Builder()
                .enabled(ENABLED.get())
                .worldEnabled(WORLD_ENABLED.get())
                .chunkEnabled(CHUNK_ENABLED.get())
                .aiEnabled(AI_ENABLED.get())
                .entityEnabled(ENTITY_ENABLED.get())
                .blockEnabled(BLOCK_ENABLED.get())
                .hopperEnabled(HOPPER_ENABLED.get())
                .shapesEnabled(SHAPES_ENABLED.get())
                .collectionsEnabled(COLLECTIONS_ENABLED.get())
                .allocEnabled(ALLOC_ENABLED.get())
                .experimentalEnabled(EXPERIMENTAL_ENABLED.get())
                .debugLogging(DEBUG_LOGGING.get())
                .build();
    }
}
