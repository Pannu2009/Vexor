package com.arzh.vexor.lightforge.common.light;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.thread.GlobalExecutors;
import com.arzh.vexor.lightforge.common.thread.SchedulingUtil;
import com.arzh.vexor.lightforge.common.util.CoordinateUtils;
import com.arzh.vexor.lightforge.common.util.WorldUtil;
import com.arzh.vexor.lightforge.common.world.ExtendedWorld;
import it.unimi.dsi.fastutil.shorts.ShortCollection;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Per-world coordinator: queues lighting work per chunk, hands it to pooled
 * block/sky propagators, and serves the vanilla reader views.
 */
public final class ForgeLightInterface {

    public static final TicketType<ChunkPos> CHUNK_WORK_TICKET = TicketType.create(
            "lightforge_chunk_work_ticket", (a, b) -> Long.compare(a.toLong(), b.toLong()));

    private static final AtomicInteger INSTANCE_COUNTER = new AtomicInteger(0);

    public final LevelLightEngine lightEngine;

    private final Level world;
    private final LightChunkGetter lightAccess;
    private final boolean hasSkyLight;
    private final boolean hasBlockLight;
    private final boolean clientSide;
    private final int minLightSection;
    private final int instanceId = INSTANCE_COUNTER.getAndIncrement();

    private final ArrayDeque<SkyForgeLightEngine> skyPool = new ArrayDeque<>();
    private final ArrayDeque<BlockForgeLightEngine> blockPool = new ArrayDeque<>();
    private final Map<Long, ChunkTasks> queue = new LinkedHashMap<>();
    private volatile boolean queueDirty;

    private final LayerLightEventListener skyReader = new Reader(true);
    private final LayerLightEventListener blockReader = new Reader(false);

    public ForgeLightInterface(LightChunkGetter lightAccess, boolean hasSkyLight,
                               boolean hasBlockLight, LevelLightEngine lightEngine) {
        this.lightAccess = lightAccess;
        this.world = lightAccess == null ? null : (Level) lightAccess.getLevel();
        this.hasSkyLight = hasSkyLight;
        this.hasBlockLight = hasBlockLight;
        this.lightEngine = lightEngine;
        this.clientSide = this.world != null && this.world.isClientSide;
        this.minLightSection = this.world == null ? 0 : WorldUtil.getMinLightSection(this.world);
    }

    // ---- propagator pool ----

    private SkyForgeLightEngine borrowSky() {
        synchronized (this.skyPool) {
            SkyForgeLightEngine engine = this.skyPool.poll();
            return engine != null ? engine : new SkyForgeLightEngine(this.world);
        }
    }

    private void releaseSky(SkyForgeLightEngine engine) {
        synchronized (this.skyPool) {
            this.skyPool.offer(engine);
        }
    }

    private BlockForgeLightEngine borrowBlock() {
        synchronized (this.blockPool) {
            BlockForgeLightEngine engine = this.blockPool.poll();
            return engine != null ? engine : new BlockForgeLightEngine(this.world);
        }
    }

    private void releaseBlock(BlockForgeLightEngine engine) {
        synchronized (this.blockPool) {
            this.blockPool.offer(engine);
        }
    }

    // ---- queue plumbing ----

    private ChunkTasks tasksFor(ChunkPos pos) {
        long key = CoordinateUtils.getChunkKey(pos);
        synchronized (this.queue) {
            ChunkTasks tasks = this.queue.get(key);
            if (tasks == null) {
                tasks = new ChunkTasks(key);
                this.queue.put(key, tasks);
                this.queueDirty = true;
                addTicket(pos, tasks);
            }
            return tasks;
        }
    }

    private void addTicket(ChunkPos pos, ChunkTasks tasks) {
        if (!this.clientSide && this.world instanceof ServerLevel serverLevel) {
            tasks.ticketAdded = true;
            // DistanceManager ticket maps are server-thread only; lighting
            // callers run on chunk/light worker threads. tell() queues FIFO
            // on the server thread, so a later remove cannot overtake this add.
            serverLevel.getServer().tell(new TickTask(0, () ->
                    serverLevel.getChunkSource().addRegionTicket(CHUNK_WORK_TICKET, pos, 0, pos)));
        }
    }

    private void removeTicket(ChunkTasks tasks) {
        if (tasks.ticketAdded && this.world instanceof ServerLevel serverLevel) {
            tasks.ticketAdded = false;
            ChunkPos pos = new ChunkPos(CoordinateUtils.getChunkX(tasks.chunkCoordinate),
                    CoordinateUtils.getChunkZ(tasks.chunkCoordinate));
            serverLevel.getServer().tell(new TickTask(0, () ->
                    serverLevel.getChunkSource().removeRegionTicket(CHUNK_WORK_TICKET, pos, 0, pos)));
        }
    }

    public boolean isQueueDirty() {
        return this.queueDirty;
    }

    public boolean hasLightWork() {
        synchronized (this.queue) {
            return !this.queue.isEmpty();
        }
    }

    public boolean hasUpdates() {
        return hasLightWork();
    }

    public void removeChunkTasks(ChunkPos pos) {
        ChunkTasks removed;
        synchronized (this.queue) {
            removed = this.queue.remove(CoordinateUtils.getChunkKey(pos));
            this.queueDirty = !this.queue.isEmpty();
        }
        if (removed != null) {
            removeTicket(removed);
            // Run discarded light tasks so futures waiting on them (chunk
            // LIGHT status) complete instead of hanging forever.
            List<Runnable> discarded;
            synchronized (removed) {
                discarded = removed.lightTasks;
                removed.lightTasks = null;
            }
            if (discarded != null) {
                for (Runnable task : discarded) {
                    try {
                        task.run();
                    } catch (Throwable ignored) {
                        // Task completes its own future exceptionally.
                    }
                }
            }
            removed.onComplete.complete(null);
        }
    }

    public void scheduleChunkLight(ChunkPos pos, Runnable run) {
        ChunkTasks tasks = tasksFor(pos);
        synchronized (tasks) {
            if (tasks.lightTasks == null) {
                tasks.lightTasks = new ArrayList<>();
            }
            tasks.lightTasks.add(run);
        }
        this.queueDirty = true;
    }

    // ---- queued requests ----

    public void checkBlock(BlockPos pos) {
        ChunkTasks tasks = tasksFor(new ChunkPos(pos));
        synchronized (tasks) {
            tasks.changedPositions.add(pos.immutable());
        }
        this.queueDirty = true;
    }

    public void propagateLightSources(ChunkPos pos) {
        scheduleChunkLight(pos, () -> {
            ChunkAccess chunk = getAnyChunkNow(pos.x, pos.z);
            if (chunk != null && !chunk.isLightCorrect()) {
                lightChunk(chunk, null);
            }
        });
    }

    public void setLightEnabled(ChunkPos pos, boolean enabled) {
        if (enabled) {
            scheduleChunkLight(pos, () -> {
                ChunkAccess chunk = getAnyChunkNow(pos.x, pos.z);
                if (chunk != null) {
                    lightChunk(chunk, ForgeLightEngine.getEmptySectionsForChunk(chunk));
                }
            });
        } else {
            removeChunkTasks(pos);
            ChunkAccess chunk = getAnyChunkNow(pos.x, pos.z);
            if (chunk instanceof ExtendedChunk extended) {
                extended.setBlockNibbles(ForgeLightEngine.getFilledEmptyLight(this.world));
                extended.setSkyNibbles(ForgeLightEngine.getFilledEmptyLight(this.world));
                chunk.setLightCorrect(false);
            }
        }
    }

    public void updateSectionStatus(SectionPos pos, boolean notReady) {
        ChunkTasks tasks = tasksFor(pos.chunk());
        synchronized (tasks) {
            if (tasks.changedSectionSet == null) {
                int total = WorldUtil.getTotalSections(this.world);
                tasks.changedSectionSet = new Boolean[total];
            }
            int index = pos.getY() - WorldUtil.getMinSection(this.world);
            if (index >= 0 && index < tasks.changedSectionSet.length) {
                ChunkAccess chunk = getAnyChunkNow(pos.getX(), pos.getZ());
                boolean empty = true;
                if (chunk != null && index < chunk.getSections().length
                        && chunk.getSections()[index] != null) {
                    empty = chunk.getSections()[index].hasOnlyAir();
                }
                tasks.changedSectionSet[index] = empty;
            }
        }
        this.queueDirty = true;
    }

    public void checkChunkEdges(int chunkX, int chunkZ) {
        checkSkyEdges(chunkX, chunkZ);
        checkBlockEdges(chunkX, chunkZ);
    }

    public void checkSkyEdges(int chunkX, int chunkZ) {
        if (!this.hasSkyLight) {
            return;
        }
        ChunkTasks tasks = tasksFor(new ChunkPos(chunkX, chunkZ));
        synchronized (tasks) {
            tasks.edgeCheckSkyAll = true;
        }
        this.queueDirty = true;
    }

    public void checkBlockEdges(int chunkX, int chunkZ) {
        if (!this.hasBlockLight) {
            return;
        }
        ChunkTasks tasks = tasksFor(new ChunkPos(chunkX, chunkZ));
        synchronized (tasks) {
            tasks.edgeCheckBlockAll = true;
        }
        this.queueDirty = true;
    }

    public void checkSkyEdges(int chunkX, int chunkZ, ShortCollection sections) {
        if (!this.hasSkyLight) {
            return;
        }
        ChunkTasks tasks = tasksFor(new ChunkPos(chunkX, chunkZ));
        synchronized (tasks) {
            if (tasks.queuedEdgeChecksSky == null) {
                tasks.queuedEdgeChecksSky = new ShortOpenHashSet();
            }
            tasks.queuedEdgeChecksSky.addAll(sections);
        }
        this.queueDirty = true;
    }

    public void checkBlockEdges(int chunkX, int chunkZ, ShortCollection sections) {
        if (!this.hasBlockLight) {
            return;
        }
        ChunkTasks tasks = tasksFor(new ChunkPos(chunkX, chunkZ));
        synchronized (tasks) {
            if (tasks.queuedEdgeChecksBlock == null) {
                tasks.queuedEdgeChecksBlock = new ShortOpenHashSet();
            }
            tasks.queuedEdgeChecksBlock.addAll(sections);
        }
        this.queueDirty = true;
    }

    // ---- execution ----

    public int runLightUpdates() {
        int processed = 0;
        while (true) {
            ChunkTasks tasks;
            synchronized (this.queue) {
                if (this.queue.isEmpty()) {
                    this.queueDirty = false;
                    break;
                }
                Long first = this.queue.keySet().iterator().next();
                tasks = this.queue.remove(first);
            }
            process(tasks);
            ++processed;
        }
        return processed;
    }

    /** Hand queued work to the worker pool when parallel lighting is on. */
    public void propagateChanges() {
        if (!GlobalExecutors.ENABLED || this.clientSide) {
            return;
        }
        List<ChunkTasks> snapshot;
        synchronized (this.queue) {
            snapshot = new ArrayList<>(this.queue.values());
            this.queue.clear();
            this.queueDirty = false;
        }
        for (ChunkTasks tasks : snapshot) {
            int chunkX = CoordinateUtils.getChunkX(tasks.chunkCoordinate);
            int chunkZ = CoordinateUtils.getChunkZ(tasks.chunkCoordinate);
            SchedulingUtil.scheduleTask(this.instanceId, () -> process(tasks), chunkX, chunkZ, 1);
        }
    }

    private void process(ChunkTasks tasks) {
        int chunkX = CoordinateUtils.getChunkX(tasks.chunkCoordinate);
        int chunkZ = CoordinateUtils.getChunkZ(tasks.chunkCoordinate);
        try {
            List<Runnable> lightTasks;
            Set<BlockPos> changed;
            Boolean[] sectionChanges;
            ShortCollection skyEdges;
            ShortCollection blockEdges;
            boolean skyAll;
            boolean blockAll;
            synchronized (tasks) {
                lightTasks = tasks.lightTasks;
                changed = Set.copyOf(tasks.changedPositions);
                sectionChanges = tasks.changedSectionSet;
                skyEdges = tasks.queuedEdgeChecksSky;
                blockEdges = tasks.queuedEdgeChecksBlock;
                skyAll = tasks.edgeCheckSkyAll;
                blockAll = tasks.edgeCheckBlockAll;
            }
            if (lightTasks != null) {
                for (Runnable task : lightTasks) {
                    task.run();
                }
            }
            if (sectionChanges != null) {
                if (this.hasSkyLight) {
                    SkyForgeLightEngine engine = borrowSky();
                    try {
                        engine.handleEmptySectionChanges(this.lightAccess, chunkX, chunkZ, sectionChanges);
                    } finally {
                        releaseSky(engine);
                    }
                }
                if (this.hasBlockLight) {
                    BlockForgeLightEngine engine = borrowBlock();
                    try {
                        engine.handleEmptySectionChanges(this.lightAccess, chunkX, chunkZ, sectionChanges);
                    } finally {
                        releaseBlock(engine);
                    }
                }
            }
            if (!changed.isEmpty()) {
                if (this.hasSkyLight) {
                    SkyForgeLightEngine engine = borrowSky();
                    try {
                        engine.blocksChangedInChunk(this.lightAccess, chunkX, chunkZ, changed);
                    } finally {
                        releaseSky(engine);
                    }
                }
                if (this.hasBlockLight) {
                    BlockForgeLightEngine engine = borrowBlock();
                    try {
                        engine.blocksChangedInChunk(this.lightAccess, chunkX, chunkZ, changed);
                    } finally {
                        releaseBlock(engine);
                    }
                }
            }
            if (skyAll || skyEdges != null) {
                SkyForgeLightEngine engine = borrowSky();
                try {
                    if (skyAll) {
                        engine.checkChunkEdges(this.lightAccess, chunkX, chunkZ);
                    } else {
                        engine.checkChunkEdges(this.lightAccess, chunkX, chunkZ, skyEdges);
                    }
                } finally {
                    releaseSky(engine);
                }
            }
            if (blockAll || blockEdges != null) {
                BlockForgeLightEngine engine = borrowBlock();
                try {
                    if (blockAll) {
                        engine.checkChunkEdges(this.lightAccess, chunkX, chunkZ);
                    } else {
                        engine.checkChunkEdges(this.lightAccess, chunkX, chunkZ, blockEdges);
                    }
                } finally {
                    releaseBlock(engine);
                }
            }
        } finally {
            removeTicket(tasks);
            tasks.onComplete.complete(null);
        }
    }

    // ---- direct operations ----

    public void lightChunk(ChunkAccess chunk, Boolean[] emptySections) {
        if (this.hasSkyLight) {
            SkyForgeLightEngine engine = borrowSky();
            try {
                engine.light(this.lightAccess, chunk, emptySections);
            } finally {
                releaseSky(engine);
            }
        }
        if (this.hasBlockLight) {
            BlockForgeLightEngine engine = borrowBlock();
            try {
                engine.light(this.lightAccess, chunk, emptySections);
            } finally {
                releaseBlock(engine);
            }
        }
        chunk.setLightCorrect(true);
    }

    public void forceLoadInChunk(ChunkAccess chunk, Boolean[] emptySections) {
        if (chunk instanceof ExtendedChunk extended) {
            if (extended.getBlockNibbles() == null) {
                extended.setBlockNibbles(ForgeLightEngine.getFilledEmptyLight(this.world));
            }
            if (extended.getSkyNibbles() == null) {
                extended.setSkyNibbles(ForgeLightEngine.getFilledEmptyLight(this.world));
            }
            if (extended.getBlockEmptinessMap() == null) {
                extended.setBlockEmptinessMap(ForgeLightEngine.emptinessMapFor(chunk, this.world));
            }
            if (extended.getSkyEmptinessMap() == null) {
                extended.setSkyEmptinessMap(ForgeLightEngine.emptinessMapFor(chunk, this.world));
            }
        }
    }

    public void loadInChunk(int chunkX, int chunkZ, Boolean[] emptySections) {
        ChunkAccess chunk = getAnyChunkNow(chunkX, chunkZ);
        if (chunk != null) {
            forceLoadInChunk(chunk, emptySections);
        }
    }

    public void relightChunks(Set<ChunkPos> chunks, Consumer<ChunkPos> chunkCallback,
                              Consumer<ChunkPos> sectionCallback) {
        for (ChunkPos pos : chunks) {
            ChunkAccess chunk = getAnyChunkNow(pos.x, pos.z);
            if (chunk != null) {
                lightChunk(chunk, null);
            }
            if (sectionCallback != null) {
                sectionCallback.accept(pos);
            }
            if (chunkCallback != null) {
                chunkCallback.accept(pos);
            }
        }
    }

    // ---- reads ----

    public boolean hasSkyLight() {
        return this.hasSkyLight;
    }

    public boolean hasBlockLight() {
        return this.hasBlockLight;
    }

    public boolean isClientSide() {
        return this.clientSide;
    }

    public Level getWorld() {
        return this.world;
    }

    public LightChunkGetter getLightAccess() {
        return this.lightAccess;
    }

    public ChunkAccess getAnyChunkNow(int chunkX, int chunkZ) {
        if (this.world instanceof ExtendedWorld extended) {
            ChunkAccess chunk = extended.getAnyChunkImmediately(chunkX, chunkZ);
            if (chunk != null) {
                return chunk;
            }
        }
        return this.lightAccess == null ? null : (ChunkAccess) this.lightAccess.getChunkForLighting(chunkX, chunkZ);
    }

    private int readValue(BlockPos pos, ChunkAccess chunk, boolean sky) {
        if (chunk == null) {
            return sky && pos.getY() > WorldUtil.getMaxBlockY(this.world) ? 15 : 0;
        }
        ExtendedChunk extended = (ExtendedChunk) chunk;
        SectionLightData[] nibbles = sky ? extended.getSkyNibbles() : extended.getBlockNibbles();
        if (nibbles == null) {
            return 0;
        }
        int sectionY = pos.getY() >> 4;
        int index = sectionY - this.minLightSection;
        if (index >= nibbles.length) {
            return sky ? 15 : 0;
        }
        if (index < 0) {
            if (!sky || nibbles[0] == null) {
                return 0;
            }
            return nibbles[0].getVisible(pos.getX() & 15, 0, pos.getZ() & 15);
        }
        SectionLightData nibble = nibbles[index];
        if (nibble == null) {
            return 0;
        }
        if (nibble.isInitialisedVisible() || nibble.isHiddenVisible()) {
            return nibble.getVisible(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
        }
        if (!sky) {
            return 0;
        }
        for (int above = index + 1; above < nibbles.length; ++above) {
            SectionLightData up = nibbles[above];
            if (up != null && (up.isInitialisedVisible() || up.isHiddenVisible())) {
                return up.getVisible(pos.getX() & 15, 0, pos.getZ() & 15);
            }
        }
        return 15;
    }

    public int getSkyLightValue(BlockPos pos, ChunkAccess chunk) {
        return this.hasSkyLight ? readValue(pos, chunk, true) : 0;
    }

    public int getBlockLightValue(BlockPos pos, ChunkAccess chunk) {
        return this.hasBlockLight ? readValue(pos, chunk, false) : 0;
    }

    public int getRawBrightness(BlockPos pos, int ambientDarkness) {
        ChunkAccess chunk = getAnyChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        int sky = getSkyLightValue(pos, chunk) - ambientDarkness;
        int block = getBlockLightValue(pos, chunk);
        return Math.max(block, sky);
    }

    public boolean hasSectionSkyLight(SectionPos pos) {
        return hasSection(pos, true);
    }

    public boolean hasSectionBlockLight(SectionPos pos) {
        return hasSection(pos, false);
    }

    private boolean hasSection(SectionPos pos, boolean sky) {
        ChunkAccess chunk = getAnyChunkNow(pos.getX(), pos.getZ());
        if (!(chunk instanceof ExtendedChunk extended)) {
            return false;
        }
        SectionLightData[] nibbles = sky ? extended.getSkyNibbles() : extended.getBlockNibbles();
        int index = pos.getY() - this.minLightSection;
        return nibbles != null && index >= 0 && index < nibbles.length
                && nibbles[index] != null && nibbles[index].isInitialisedVisible();
    }

    public LayerLightEventListener getSkyReader() {
        return this.skyReader;
    }

    public LayerLightEventListener getBlockReader() {
        return this.blockReader;
    }

    public static final class ChunkTasks {
        public final long chunkCoordinate;
        public final Set<BlockPos> changedPositions = new java.util.HashSet<>();
        public Boolean[] changedSectionSet;
        public ShortOpenHashSet queuedEdgeChecksSky;
        public ShortOpenHashSet queuedEdgeChecksBlock;
        public List<Runnable> lightTasks;
        public boolean edgeCheckSkyAll;
        public boolean edgeCheckBlockAll;
        public boolean ticketAdded;
        public final CompletableFuture<Void> onComplete = new CompletableFuture<>();

        ChunkTasks(long chunkCoordinate) {
            this.chunkCoordinate = chunkCoordinate;
        }
    }

    private final class Reader implements LayerLightEventListener {
        private final boolean sky;

        Reader(boolean sky) {
            this.sky = sky;
        }

        @Override
        public void checkBlock(BlockPos pos) {
            ForgeLightInterface.this.checkBlock(pos);
        }

        @Override
        public boolean hasLightWork() {
            return ForgeLightInterface.this.hasLightWork();
        }

        @Override
        public int runLightUpdates() {
            return ForgeLightInterface.this.runLightUpdates();
        }

        @Override
        public void propagateLightSources(ChunkPos pos) {
            ForgeLightInterface.this.propagateLightSources(pos);
        }

        @Override
        public void setLightEnabled(ChunkPos pos, boolean enabled) {
            ForgeLightInterface.this.setLightEnabled(pos, enabled);
        }

        @Override
        public DataLayer getDataLayerData(SectionPos pos) {
            ChunkAccess chunk = getAnyChunkNow(pos.getX(), pos.getZ());
            if (!(chunk instanceof ExtendedChunk extended)) {
                return null;
            }
            SectionLightData[] nibbles = this.sky ? extended.getSkyNibbles() : extended.getBlockNibbles();
            int index = pos.getY() - ForgeLightInterface.this.minLightSection;
            if (nibbles == null || index < 0 || index >= nibbles.length || nibbles[index] == null
                    || nibbles[index].isUninitialisedVisible()) {
                return null;
            }
            return nibbles[index].toVanillaNibble();
        }

        @Override
        public int getLightValue(BlockPos pos) {
            ChunkAccess chunk = getAnyChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            return this.sky ? getSkyLightValue(pos, chunk) : getBlockLightValue(pos, chunk);
        }

        @Override
        public void updateSectionStatus(SectionPos pos, boolean notReady) {
            ForgeLightInterface.this.updateSectionStatus(pos, notReady);
        }
    }
}
