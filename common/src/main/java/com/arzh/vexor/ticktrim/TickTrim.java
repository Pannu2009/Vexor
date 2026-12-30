package com.arzh.vexor.ticktrim;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point and shared hooks for TickTrim, Vexor's distance-based
 * entity / block-entity tick throttling.
 */
public final class TickTrim {

    /** Config file base name. Kept from the previous module so existing
     *  user configs (config/immersive_optimization.json) keep loading. */
    public static final String CONFIG_NAME = "immersive_optimization";

    public static final Logger LOG = LoggerFactory.getLogger("vexor");

    /** Supplies the set of packed chunk positions that count as force-loaded. */
    public interface ForcedChunkSource {
        LongSet forcedChunks(ServerLevel level);
    }

    private static volatile ForcedChunkSource chunkSource =
            level -> new LongOpenHashSet(level.getForcedChunks());

    private TickTrim() {
    }

    public static void installChunkSource(ForcedChunkSource source) {
        chunkSource = source;
    }

    public static LongSet forcedChunks(ServerLevel level) {
        return chunkSource.forcedChunks(level);
    }
}
