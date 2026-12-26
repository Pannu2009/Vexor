package com.arzh.vexor.logic.wiring;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * NeoForge event adapter for the logic services — drop-in sketch,
 * compile-UNVERIFIED and runtime NOT_RUN.
 *
 * <p>There are no Minecraft/NeoForge jars in this tree, so every
 * game/loader API signature below is marked {@code // VERIFY L3-Vnn}
 * and must be checked against the pinned 1.21.1 / NeoForge 21.1.x
 * mappings before this file is promoted out of {@code lanes/lane3}.
 * The only loader pattern taken from the local tree is
 * {@code NeoForge.EVENT_BUS.addListener(...)} as used by
 * {@code VexorClientEntry} (itself compile-unverified).
 *
 * <p>What events can and cannot do here, plainly:
 * <ul>
 *   <li>Can: maintain the shadow entity index (join/leave/resync),
 *       drain the deferred queue per server tick, prune on chunk /
 *       level unload, clear state on server stop, log diagnostics.</li>
 *   <li>Cannot: replace vanilla's own entity queries, collision
 *       search, block-entity tick loop, or AI goal evaluation. No
 *       event used here cancels or substitutes those calls, and this
 *       file deliberately cancels nothing. That interception, if
 *       ever wanted, is a separate mixin lane with a fail-open mixin
 *       config ({@code required: false}, {@code defaultRequire: 0},
 *       per docs/PLATFORM.md) calling into {@link LogicServices}.</li>
 * </ul>
 *
 * <p>Side warning: the current entrypoint is {@code Dist.CLIENT}
 * and {@code neoforge.mods.toml} declares {@code side = "CLIENT"}.
 * Server logic wiring needs a common/server registration path and a
 * mods.toml side decision (VERIFY L3-V01) — do not just call
 * {@link #install} from the client entrypoint and assume a dedicated
 * server will run it. In singleplayer the integrated server may
 * still fire these events; that too is VERIFY, not assumed.
 *
 * <p>Every handler is fail-open: an exception is counted by the
 * services' latches or swallowed here after one log line, and
 * vanilla behaviour continues untouched.
 */
public final class NeoForgeLogicEvents {

    private final LogicServices services;
    private final LogicWiringConfig config;
    private final Consumer<String> logSink;
    private long tick;
    private boolean handlerErrorLogged;

    private NeoForgeLogicEvents(LogicServices services,
                                Consumer<String> logSink) {
        this.services = services;
        this.config = services.config();
        this.logSink = logSink;
    }

    /**
     * Register all handlers on the game event bus.
     *
     * <p>Call once, from a common/server mod-construction path
     * (VERIFY L3-V01: which entrypoint, and the mods.toml side that
     * makes a dedicated server load it). Registering twice would
     * double-count joins and double-drain the queue; the integrator
     * owns the once-only guarantee.
     */
    public static NeoForgeLogicEvents install(LogicServices services,
                                              Consumer<String> logSink) {
        Objects.requireNonNull(services, "services");
        NeoForgeLogicEvents events = new NeoForgeLogicEvents(services,
                logSink != null ? logSink : message -> { });
        // VERIFY L3-V02: NeoForge.EVENT_BUS exists in 21.1.x and
        // addListener(Consumer<T>) infers the event type from the
        // method reference (pattern copied from VexorClientEntry in
        // this tree, which is itself compile-unverified).
        NeoForge.EVENT_BUS.addListener(events::onServerTickPost);
        NeoForge.EVENT_BUS.addListener(events::onEntityJoinLevel);
        NeoForge.EVENT_BUS.addListener(events::onEntityLeaveLevel);
        NeoForge.EVENT_BUS.addListener(events::onChunkUnload);
        NeoForge.EVENT_BUS.addListener(events::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(events::onServerStopping);
        return events;
    }

    // ---------------------------------------------------------------
    // Server tick: drain deferred queue, periodic grid resync.
    // ---------------------------------------------------------------

    // VERIFY L3-V03: ServerTickEvent.Post exists in 21.1.x, fires
    // once per server tick on the server thread, and is the right
    // phase for housekeeping (vs. Pre). The tick counter here is
    // the wiring's own, so no server tick-count API is assumed.
    private void onServerTickPost(ServerTickEvent.Post event) {
        tick++;
        guard("server-tick", () -> {
            services.onServerTick(tick);
            if (config.shadowEntityGrid
                    && tick % config.gridResyncIntervalTicks == 0) {
                resyncAllDimensions(event);
            }
        });
    }

    private void resyncAllDimensions(ServerTickEvent.Post event) {
        // VERIFY L3-V04: event.getServer() returns the MinecraftServer
        // and getAllLevels() iterates its ServerLevels in 1.21.1.
        for (ServerLevel level : event.getServer().getAllLevels()) {
            List<LogicServices.EntitySnapshot> snapshot = new ArrayList<>();
            // VERIFY L3-V05: ServerLevel.getAllEntities() iterates
            // every loaded entity in 1.21.1 (name, return type, and
            // whether it includes entities in unloaded chunks).
            for (Entity entity : level.getAllEntities()) {
                snapshot.add(snapshotOf(entity));
            }
            services.resyncDimension(dimensionKey(level), snapshot, tick);
        }
    }

    // ---------------------------------------------------------------
    // Shadow index maintenance.
    // ---------------------------------------------------------------

    // VERIFY L3-V06: EntityJoinLevelEvent / EntityLeaveLevelEvent
    // exist in 21.1.x with getEntity()/getLevel(), fire on the
    // server thread for server levels, and leave fires for every
    // removal path (death, despawn, chunk unload, dimension change).
    // Any missed leave is corrected by the periodic resync; that is
    // why query serving stays default-off.
    private void onEntityJoinLevel(EntityJoinLevelEvent event) {
        guard("entity-join", () -> {
            if (!(event.getLevel() instanceof Level level)) {
                return;
            }
            if (isClientSide(level)) {
                return;
            }
            Entity entity = event.getEntity();
            services.onEntityJoin(dimensionKey(level), entityId(entity),
                    entity.getX(), entity.getY(), entity.getZ());
            // VERIFY L3-V07: Entity.getX()/getY()/getZ() are the
            // current position accessors in 1.21.1 mappings.
        });
    }

    private void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        guard("entity-leave", () -> {
            if (!(event.getLevel() instanceof Level level)) {
                return;
            }
            if (isClientSide(level)) {
                return;
            }
            services.onEntityLeave(dimensionKey(level),
                    entityId(event.getEntity()));
        });
    }

    // NOTE on movement: no per-entity move handler is registered.
    // If 21.1.x has an entity-tick event (VERIFY L3-V08: existence,
    // phase, per-entity cost), feeding onEntityMoved from it is the
    // only way positions stay current between resyncs, and it is
    // gated by config.entityMoveTracking (default off) because the
    // update cost may exceed the query saving. Until then,
    // LogicServices refuses to serve queries from stale positions.

    // ---------------------------------------------------------------
    // Pruning + shutdown.
    // ---------------------------------------------------------------

    // VERIFY L3-V09: ChunkEvent.Unload exists in 21.1.x with
    // getLevel()/getChunk(), LevelChunk.getPos() returns a ChunkPos
    // with x/z fields (or accessors), and it fires server-side.
    private void onChunkUnload(ChunkEvent.Unload event) {
        guard("chunk-unload", () -> {
            if (!(event.getLevel() instanceof Level level)) {
                return;
            }
            if (isClientSide(level)) {
                return;
            }
            if (!(event.getChunk() instanceof LevelChunk chunk)) {
                return;
            }
            long chunkKey = chunkKey(chunk.getPos().x, chunk.getPos().z);
            services.onChunkUnload(dimensionKey(level), chunkKey);
        });
    }

    // VERIFY L3-V10: LevelEvent.Unload exists in 21.1.x with
    // getLevel(), and fires for server levels on unload/shutdown.
    private void onLevelUnload(LevelEvent.Unload event) {
        guard("level-unload", () -> {
            if (!(event.getLevel() instanceof Level level)) {
                return;
            }
            if (isClientSide(level)) {
                return;
            }
            services.onDimensionUnload(dimensionKey(level));
        });
    }

    // VERIFY L3-V11: ServerStoppingEvent exists in 21.1.x and fires
    // once per server shutdown (including integrated-server exit to
    // title), after which per-world state must not leak into the
    // next world.
    private void onServerStopping(ServerStoppingEvent event) {
        guard("server-stopping", services::shutdown);
    }

    // ---------------------------------------------------------------
    // Adapter helpers — every game API touch is a VERIFY point.
    // ---------------------------------------------------------------

    private static LogicServices.EntitySnapshot snapshotOf(Entity entity) {
        return new LogicServices.EntitySnapshot(entityId(entity),
                entity.getX(), entity.getY(), entity.getZ());
    }

    private static long entityId(Entity entity) {
        // VERIFY L3-V12: Entity.getId() returns the per-level int id
        // in 1.21.1, unique among loaded entities in one level and
        // stable while the entity stays loaded. The grid is keyed
        // per dimension precisely because this id is not global.
        return entity.getId();
    }

    private static boolean isClientSide(Level level) {
        // VERIFY L3-V13: Level.isClientSide() (method vs. field
        // isClientSide) in 1.21.1 mappings.
        return level.isClientSide();
    }

    private static String dimensionKey(Level level) {
        // VERIFY L3-V14: Level.dimension() returns a ResourceKey<Level>
        // whose location() gives a stable dimension id string
        // (e.g. "minecraft:overworld") in 1.21.1.
        return level.dimension().location().toString();
    }

    /** Own packing for chunk coords; no game packing assumed. */
    static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFF_FFFFL);
    }

    /**
     * Opaque block-entity position key for a future interception
     * caller. Own packing of block coords (26/12/26 bits, signed):
     * covers x/z within ±33M and y within ±2048, beyond the world
     * border and build height; no game BlockPos packing assumed.
     */
    static long positionKey(int x, int y, int z) {
        return ((long) (x & 0x3FF_FFFF) << 38)
                | ((long) (z & 0x3FF_FFFF) << 12)
                | (y & 0xFFFL);
    }

    /** Fail-open handler wrapper: log once, never throw to the bus. */
    private void guard(String stage, Runnable work) {
        try {
            work.run();
        } catch (Throwable t) {
            if (!handlerErrorLogged) {
                handlerErrorLogged = true;
                try {
                    logSink.accept("VEXOR logic event handler failed "
                            + "(fail-open, vanilla continues): " + stage
                            + " (" + t + ")");
                } catch (Throwable ignored) {
                    // Logging must never break the handler.
                }
            }
        }
    }
}
