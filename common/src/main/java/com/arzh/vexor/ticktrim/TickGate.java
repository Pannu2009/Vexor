package com.arzh.vexor.ticktrim;

import com.arzh.vexor.debugmodule.SafeMode;
import com.arzh.vexor.ticktrim.config.TickTrimConfig;
import com.arzh.vexor.ticktrim.mixin.EntityTickListAccess;
import com.arzh.vexor.ticktrim.mixin.ServerLevelAccess;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Decides which entities and block entities may tick on a given tick.
 *
 * A background worker recomputes a "level" per entity roughly twice a
 * second: level N means the entity ticks once every N ticks. Levels rise
 * with distance from the nearest player. The tick hooks themselves only do
 * a map lookup and a modulo, so the hot path stays cheap.
 */
public final class TickGate {

    public static final TickGate INSTANCE = new TickGate();

    private static final long WORKER_PERIOD_MS = 500;
    private static final int STRESS_CAP = 600;
    private static final long CHUNK_CACHE_CLEAR_INTERVAL = 207;
    private static final double NO_PLAYER_DISTANCE_SQ = 999999.0;
    private static final int CHUNK_COORD_LIMIT = 300000;

    /** Client-supplied camera test; null on a dedicated server. */
    public interface ViewTest {
        boolean isVisible(AABB box);
    }

    private volatile ViewTest viewTest;

    private final Map<ResourceLocation, LevelState> levels = new ConcurrentHashMap<>();

    private TickGate() {
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /** Called when a server starts loading its levels. */
    public static void attachServer(MinecraftServer server) {
        // Audit 26.28: no off-thread live-state reads. Refresh runs on
        // the server thread from beginLevelTick every 10 ticks; features
        // default off, so the common path is a counter increment.
        INSTANCE.reset();
    }

    public void reset() {
        levels.clear();
        viewTest = null;
    }

    public void installViewTest(ViewTest test) {
        viewTest = test; // always replace: stale frustum culls wrongly
    }

    // ------------------------------------------------------------------
    // Per-level state
    // ------------------------------------------------------------------

    public static final class Counters {
        double tickShare;
        int entities;
        int distanceCulled;
        int trackingCulled;
        int viewportCulled;

        void clear() {
            tickShare = 0;
            entities = 0;
            distanceCulled = 0;
            trackingCulled = 0;
            viewportCulled = 0;
        }
    }

    public static final class LevelState {
        /** Mirrors the dimensions config entry; false disables all
         *  throttling in this dimension (checked in the tick gates). */
        public volatile boolean active;

        long tickCount;
        volatile int stress;
        int lifetimeStress;

        Counters current = new Counters();
        Counters published = new Counters();

        volatile Map<Integer, Integer> entityLevels = Map.of();
        volatile LongSet forcedChunks = LongSets.EMPTY_SET;
        final Map<Long, Integer> chunkLevels = new ConcurrentHashMap<>();

        LevelState(ResourceLocation dimension) {
            active = TickTrimConfig.get().dimensions.getOrDefault(dimension.toString(), true);
        }

        public int entityCount() {
            return published.entities;
        }

        public String describe() {
            Counters c = published;
            return "Rate %2.1f%%, %d entities, %d stress, %d stressed | culled %2.1f%% distance, %2.1f%% tracking, %2.1f%% viewport".formatted(
                    c.entities == 0 ? 0 : c.tickShare / c.entities * 100,
                    c.entities,
                    stress,
                    lifetimeStress,
                    c.entities == 0 ? 0 : (float) c.distanceCulled / c.entities * 100,
                    c.entities == 0 ? 0 : (float) c.trackingCulled / c.entities * 100,
                    c.entities == 0 ? 0 : (float) c.viewportCulled / c.entities * 100);
        }
    }

    @Nullable
    public LevelState stateFor(Level level) {
        return levels.get(level.dimension().location());
    }

    public Map<ResourceLocation, LevelState> allStates() {
        return Map.copyOf(levels);
    }

    // ------------------------------------------------------------------
    // Server-thread bookkeeping
    // ------------------------------------------------------------------

    /** Runs at the head of every level tick: stress tracking + tick count. */
    public void beginLevelTick(ServerLevel level) {
        LevelState state = stateFor(level);
        if (state == null) {
            // First tick for this dimension. State must be created here:
            // refreshLevel is only reached from below, so returning early
            // (the old behaviour) left entityLevels/chunkLevels permanently
            // empty and TickTrim silently did nothing when enabled.
            TickTrimConfig config = TickTrimConfig.get();
            if (SafeMode.isEnabled()
                    || (!config.enableEntities && !config.enableBlockEntities)) {
                return;
            }
            state = levels.computeIfAbsent(
                    level.dimension().location(), LevelState::new);
            try { refreshLevel(level); } catch (RuntimeException ignored) {}
        }
        int thresholdMs = TickTrimConfig.get().stressedThreshold;
        boolean stressed = thresholdMs > 0
                && level.getServer().getAverageTickTimeNanos() > thresholdMs * 1_000_000L;
        if (stressed) {
            state.stress = Math.min(STRESS_CAP, state.stress + 2);
            state.lifetimeStress++;
        } else {
            state.stress = Math.max(0, state.stress - 1);
        }
        state.tickCount++;
        if (state.tickCount % 207 == 0) state.chunkLevels.clear();
        if (state.tickCount % 10 == 0) {
            try { refreshLevel(level); } catch (RuntimeException ignored) {}
        }
    }

    // ------------------------------------------------------------------
    // Worker pass
    // ------------------------------------------------------------------

    private void refreshLevel(ServerLevel level) {
        LevelState state = levels.computeIfAbsent(level.dimension().location(), LevelState::new);
        TickTrimConfig config = TickTrimConfig.get();
        state.active = config.dimensions.getOrDefault(
                level.dimension().location().toString(), true);
        if (!state.active) {
            state.entityLevels = Map.of();
            state.chunkLevels.clear();
            return;
        }

        Counters swap = state.published;
        state.published = state.current;
        state.current = swap;
        state.current.clear();

        state.forcedChunks = config.optimizeForceLoadedChunks
                ? LongSets.EMPTY_SET
                : TickTrim.forcedChunks(level);

        // Chunk levels are pure player-distance, so they go stale as
        // players move. Recompute from scratch each refresh (every 10
        // ticks) instead of only on the 207-tick backstop clear; cost is
        // one player-loop per ticking chunk per refresh.
        state.chunkLevels.clear();

        if (!config.enableEntities) {
            state.entityLevels = Map.of();
            return;
        }

        Map<Integer, Integer> next = new HashMap<>();
        Int2ObjectMap<Entity> ticking =
                ((EntityTickListAccess) ((ServerLevelAccess) level).vexor$entityTickList()).vexor$active();
        for (Entity entity : ticking.values()) {
            if (entity == null) {
                continue;
            }
            int entityLevel = computeEntityLevel(state, level, entity, config);
            if (entityLevel > 1) {
                next.put(entity.getId(), entityLevel);
            }
            state.current.tickShare += 1.0 / Math.max(1, entityLevel);
            state.current.entities++;
        }
        state.entityLevels = Map.copyOf(next);
    }

    private int computeEntityLevel(LevelState state, ServerLevel level, Entity entity, TickTrimConfig config) {
        if (config.isExempt(entity.getType())) {
            return 0;
        }
        if (!config.cullProjectiles && entity instanceof Projectile) {
            return 0;
        }
        if (state.forcedChunks.contains(entity.chunkPosition().toLong())) {
            return 0;
        }

        double nearestSq = NO_PLAYER_DISTANCE_SQ;
        for (Player player : level.players()) {
            nearestSq = Math.min(nearestSq, player.distanceToSqr(entity));
        }

        boolean lonePlayerIntegrated = !level.getServer().isDedicatedServer()
                && level.players().size() == 1;
        int perLevel = config.blocksPerLevel;

        if (config.enableDistanceCulling && lonePlayerIntegrated
                && !entity.shouldRenderAtSqrDistance(nearestSq)) {
            perLevel = config.blocksPerLevelDistanceCulled;
            state.current.distanceCulled++;
        }

        if (config.enableTrackingCulling && perLevel > config.blocksPerLevelTrackingCulled) {
            int trackingBlocks = level.getServer()
                    .getScaledTrackingDistance(entity.getType().clientTrackingRange() * 16);
            if (nearestSq > (double) trackingBlocks * trackingBlocks) {
                perLevel = config.blocksPerLevelTrackingCulled;
                state.current.trackingCulled++;
            }
        }

        ViewTest view = viewTest;
        if (config.enableViewportCulling && perLevel > config.blocksPerLevelViewportCulled
                && lonePlayerIntegrated && view != null
                && !view.isVisible(entity.getBoundingBox())) {
            perLevel = config.blocksPerLevelViewportCulled;
            state.current.viewportCulled++;
        }

        double stressScale = 1.0 - (double) state.stress / STRESS_CAP * config.minDecreaseFactor;
        int effectivePerLevel = (int) (perLevel * stressScale);
        int raw = (int) ((Math.sqrt(nearestSq) - config.minDistance) / Math.max(2, effectivePerLevel)) + 1;
        return Math.min(config.maxLevel, Math.max(1, raw));
    }

    // ------------------------------------------------------------------
    // Tick gates (server thread, hot path)
    // ------------------------------------------------------------------

    public boolean entityMayTick(Entity entity) {
        if (SafeMode.isEnabled()
                || !TickTrimConfig.get().enableEntities || entity.noCulling) {
            return true;
        }
        LevelState state = levels.get(entity.level().dimension().location());
        if (state == null || !state.active) {
            return true;
        }
        Integer entityLevel = state.entityLevels.get(entity.getId());
        if (entityLevel == null || entityLevel <= 1) {
            return true;
        }
        return (state.tickCount + entity.getId()) % entityLevel == 0;
    }

    /** @param packedChunkPos chunk position packed with ChunkPos.asLong */
    public boolean blockEntitiesMayTick(Level level, long packedChunkPos) {
        if (SafeMode.isEnabled() || !TickTrimConfig.get().enableBlockEntities) {
            return true;
        }
        LevelState state = stateFor(level);
        if (state == null || !state.active || state.forcedChunks.contains(packedChunkPos)) {
            return true;
        }
        int chunkLevel = state.chunkLevels.computeIfAbsent(
                packedChunkPos, pos -> computeChunkLevel(level, pos));
        return chunkLevel < 1 || Math.floorMod(level.getGameTime() + splitmix64(packedChunkPos), chunkLevel) == 0;
    }

    private static long splitmix64(long x) {
        x += 0x9E3779B97F4A7C15L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return x ^ (x >>> 31);
    }

    private int computeChunkLevel(Level level, long packedChunkPos) {
        TickTrimConfig config = TickTrimConfig.get();
        int chunkX = ChunkPos.getX(packedChunkPos);
        int chunkZ = ChunkPos.getZ(packedChunkPos);
        if (chunkX < -CHUNK_COORD_LIMIT || chunkX > CHUNK_COORD_LIMIT
                || chunkZ < -CHUNK_COORD_LIMIT || chunkZ > CHUNK_COORD_LIMIT) {
            return -1;
        }
        if (config.blocksPerLevelBlockEntities <= 0 || level.players().isEmpty()) {
            return -1;
        }

        double nearestChunkSq = Double.MAX_VALUE;
        for (Player player : level.players()) {
            double dx = (player.getBlockX() >> 4) - chunkX;
            double dz = (player.getBlockZ() >> 4) - chunkZ;
            nearestChunkSq = Math.min(nearestChunkSq, dx * dx + dz * dz);
        }
        int raw = (int) ((Math.sqrt(nearestChunkSq * 256) - config.minDistance)
                / config.blocksPerLevelBlockEntities) + 1;
        return Math.min(raw, config.maxLevel);
    }
}
