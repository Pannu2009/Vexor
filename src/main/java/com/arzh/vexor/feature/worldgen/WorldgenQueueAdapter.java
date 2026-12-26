/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. */
package com.arzh.vexor.feature.worldgen;

import com.mojang.logging.LogUtils;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Dormant adapter for swarm section 12 (worldgen task queue, provenance
 * eligible declared). Lifecycle is wired: one queue per server process,
 * drained once per server tick, dimension entries cancelled on level
 * unload, everything cleared on server stop. There is deliberately NO
 * producer hook yet and NO user toggle: nothing offers work, so enabling
 * a switch would be a disconnected control. The queue therefore changes
 * no gameplay and no chunk loading today; it is infrastructure awaiting
 * a proven chunk-request producer (see docs/SWARM-INTEGRATION.md).
 * Drained tasks (none, until a producer exists) are completed, never
 * executed blindly: a future producer must re-check wanted-ness first.
 */
public final class WorldgenQueueAdapter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final WorldgenTaskQueue QUEUE =
            new WorldgenTaskQueue(512, 8, 64, 100, 64, 0);
    private static long serverTick;
    private static boolean registered;

    private WorldgenQueueAdapter() {}

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            serverTick++;
            for (WorldgenTask task : QUEUE.drainForTick(serverTick)) {
                // No producer/executor yet: complete so in-flight slots
                // can never leak if a producer is added before execution.
                QUEUE.complete(task.key());
            }
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel() instanceof Level level) {
                int dropped = QUEUE.cancelDimension(
                        level.dimension().location().toString());
                if (dropped > 0) {
                    LOGGER.debug("VEXOR worldgen queue: cancelled {} tasks for {}",
                            dropped, level.dimension().location());
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> QUEUE.clear());
    }

    /** Future producer entry point. Nothing calls this yet. */
    public static WorldgenTaskQueue.OfferOutcome offer(WorldgenTask task) {
        return QUEUE.offer(task, serverTick);
    }

    public static WorldgenTaskQueue.Stats stats() {
        return QUEUE.stats();
    }
}
