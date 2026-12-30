package com.arzh.vexor.lightforge.common.light;

import com.arzh.vexor.lightforge.common.blockstate.ExtendedAbstractBlockState;
import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.util.CoordinateUtils;
import com.arzh.vexor.lightforge.common.util.WorldUtil;
import it.unimi.dsi.fastutil.shorts.ShortCollection;
import it.unimi.dsi.fastutil.shorts.ShortIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Base propagator for one light layer. Propagation is a two-phase flood fill:
 * a decrease pass removes light that a changed cell used to supply, then an
 * increase pass re-lights from every surviving source on the boundary. Work
 * items are packed positions in growable ring buffers.
 */
public abstract class ForgeLightEngine {

    protected static final BlockState AIR = Blocks.AIR.defaultBlockState();
    protected static final Direction[] DIRECTIONS = Direction.values();

    protected final boolean skylight;
    protected final Level world;
    protected final boolean clientSide;
    protected final int minSection;
    protected final int maxSection;
    protected final int minLightSection;
    protected final int maxLightSection;
    protected final int totalLightSections;

    private final Map<Long, ChunkAccess> chunkCache = new HashMap<>();
    private final Set<Long> touchedChunks = new HashSet<>();
    private final WorkQueue increaseQueue = new WorkQueue();
    private final WorkQueue decreaseQueue = new WorkQueue();
    private final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos scratchPos2 = new BlockPos.MutableBlockPos();
    private long forcedChunkKey = Long.MIN_VALUE;

    protected ForgeLightEngine(boolean skylight, Level world) {
        this.skylight = skylight;
        this.world = world;
        this.clientSide = world != null && world.isClientSide;
        this.minSection = WorldUtil.getMinSection(world);
        this.maxSection = WorldUtil.getMaxSection(world);
        this.minLightSection = this.minSection - 1;
        this.maxLightSection = this.maxSection + 1;
        this.totalLightSections = this.maxLightSection - this.minLightSection + 1;
    }

    // ---- per-layer storage hooks ----

    protected abstract SectionLightData[] nibblesOn(ChunkAccess chunk);

    protected abstract void storeNibbles(ChunkAccess chunk, SectionLightData[] nibbles);

    protected abstract boolean[] emptinessOn(ChunkAccess chunk);

    protected abstract void storeEmptiness(ChunkAccess chunk, boolean[] map);

    protected boolean canUseChunk(ChunkAccess chunk) {
        if (chunk == null) {
            return false;
        }
        if (this.clientSide) {
            return true;
        }
        ChunkPos pos = chunk.getPos();
        if (CoordinateUtils.getChunkKey(pos.x, pos.z) == this.forcedChunkKey) {
            return true;
        }
        ChunkStatus status = chunk.getPersistedStatus();
        return chunk.isLightCorrect() || (status != null && status.isOrAfter(ChunkStatus.LIGHT));
    }

    // ---- cache management ----

    protected final void setupCaches(LightChunkGetter access, int centerChunkX, int centerChunkZ) {
        this.chunkCache.clear();
        this.touchedChunks.clear();
        for (int dz = -2; dz <= 2; ++dz) {
            for (int dx = -2; dx <= 2; ++dx) {
                int cx = centerChunkX + dx;
                int cz = centerChunkZ + dz;
                ChunkAccess chunk = access == null ? null : (ChunkAccess) access.getChunkForLighting(cx, cz);
                if (chunk != null) {
                    this.chunkCache.put(CoordinateUtils.getChunkKey(cx, cz), chunk);
                }
            }
        }
    }

    protected final void destroyCaches() {
        publishTouched();
        this.chunkCache.clear();
        this.touchedChunks.clear();
        this.increaseQueue.clear();
        this.decreaseQueue.clear();
    }

    protected final ChunkAccess chunkAt(int chunkX, int chunkZ) {
        return this.chunkCache.get(CoordinateUtils.getChunkKey(chunkX, chunkZ));
    }

    protected final void cacheChunk(ChunkAccess chunk) {
        if (chunk != null) {
            ChunkPos pos = chunk.getPos();
            this.chunkCache.put(CoordinateUtils.getChunkKey(pos.x, pos.z), chunk);
        }
    }

    private void publishTouched() {
        for (Long key : this.touchedChunks) {
            ChunkAccess chunk = this.chunkCache.get(key);
            if (chunk == null) {
                continue;
            }
            SectionLightData[] nibbles = nibblesOn(chunk);
            if (nibbles != null) {
                for (SectionLightData nibble : nibbles) {
                    if (nibble != null) {
                        nibble.updateVisible();
                    }
                }
            }
        }
        this.touchedChunks.clear();
    }

    protected final SectionLightData[] ensureNibbles(ChunkAccess chunk) {
        SectionLightData[] nibbles = nibblesOn(chunk);
        if (nibbles == null || nibbles.length != this.totalLightSections) {
            SectionLightData[] fresh = new SectionLightData[this.totalLightSections];
            for (int i = 0; i < fresh.length; ++i) {
                fresh[i] = nibbles != null && i < nibbles.length && nibbles[i] != null
                        ? nibbles[i] : new SectionLightData();
            }
            storeNibbles(chunk, fresh);
            nibbles = fresh;
        }
        return nibbles;
    }

    public static boolean[] emptinessMapFor(ChunkAccess chunk, LevelHeightAccessor world) {
        return emptinessMapFor(chunk == null ? null : chunk.getSections(), world);
    }

    public static boolean[] emptinessMapFor(LevelChunkSection[] sections,
                                            LevelHeightAccessor world) {
        int total = WorldUtil.getTotalLightSections(world);
        int minLight = WorldUtil.getMinLightSection(world);
        int min = WorldUtil.getMinSection(world);
        boolean[] map = new boolean[total];
        for (int i = 0; i < total; ++i) {
            int sectionY = minLight + i;
            int index = sectionY - min;
            map[i] = sections == null || index < 0 || index >= sections.length
                    || sections[index] == null || sections[index].hasOnlyAir();
        }
        return map;
    }

    protected final boolean[] ensureEmptiness(ChunkAccess chunk) {
        boolean[] map = emptinessOn(chunk);
        if (map == null || map.length != this.totalLightSections) {
            map = emptinessMapFor(chunk, this.world);
            storeEmptiness(chunk, map);
        }
        return map;
    }

    public static SectionLightData[] getFilledEmptyLight(LevelHeightAccessor world) {
        int total = WorldUtil.getTotalLightSections(world);
        SectionLightData[] nibbles = new SectionLightData[total];
        for (int i = 0; i < total; ++i) {
            nibbles[i] = new SectionLightData();
            nibbles[i].setNull();
            nibbles[i].updateVisible();
        }
        return nibbles;
    }

    public static Boolean[] getEmptySectionsForChunk(ChunkAccess chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        Boolean[] empty = new Boolean[sections.length];
        for (int i = 0; i < sections.length; ++i) {
            empty[i] = sections[i] == null || sections[i].hasOnlyAir();
        }
        return empty;
    }

    // ---- cell access ----

    protected final BlockState blockStateAt(int x, int y, int z) {
        int sectionY = y >> 4;
        if (sectionY < this.minSection || sectionY > this.maxSection) {
            return AIR;
        }
        ChunkAccess chunk = chunkAt(x >> 4, z >> 4);
        if (chunk == null) {
            return AIR;
        }
        LevelChunkSection section = chunk.getSections()[sectionY - this.minSection];
        if (section == null || section.hasOnlyAir()) {
            return AIR;
        }
        return section.getBlockState(x & 15, y & 15, z & 15);
    }

    protected final int lightAt(int x, int y, int z) {
        int sectionY = y >> 4;
        if (sectionY > this.maxLightSection) {
            return this.skylight ? 15 : 0;
        }
        ChunkAccess chunk = chunkAt(x >> 4, z >> 4);
        if (chunk == null) {
            return 0;
        }
        SectionLightData[] nibbles = nibblesOn(chunk);
        if (nibbles == null) {
            return 0;
        }
        if (sectionY < this.minLightSection) {
            if (!this.skylight) {
                return 0;
            }
            SectionLightData lowest = nibbles[0];
            return lowest == null ? 0 : lowest.getUpdating(x & 15, 0, z & 15);
        }
        SectionLightData nibble = nibbles[sectionY - this.minLightSection];
        if (nibble == null) {
            return 0;
        }
        if (nibble.isInitialisedUpdating() || nibble.isHiddenUpdating()) {
            return nibble.getUpdating(x & 15, y & 15, z & 15);
        }
        if (!this.skylight) {
            return 0;
        }
        // Unstored sky section: value is extruded from the section above.
        for (int above = sectionY + 1; above <= this.maxLightSection; ++above) {
            SectionLightData up = nibbles[above - this.minLightSection];
            if (up != null && (up.isInitialisedUpdating() || up.isHiddenUpdating())) {
                return up.getUpdating(x & 15, 0, z & 15);
            }
        }
        return 15;
    }

    /** Returns false when the cell cannot be written (chunk absent or not usable). */
    protected final boolean setLight(int x, int y, int z, int level) {
        int sectionY = y >> 4;
        if (sectionY < this.minLightSection || sectionY > this.maxLightSection) {
            return false;
        }
        ChunkAccess chunk = chunkAt(x >> 4, z >> 4);
        if (!canUseChunk(chunk)) {
            return false;
        }
        SectionLightData[] nibbles = ensureNibbles(chunk);
        SectionLightData nibble = nibbles[sectionY - this.minLightSection];
        if (this.skylight && !nibble.isInitialisedUpdating() && !nibble.isHiddenUpdating()) {
            int aboveIndex = sectionY + 1 - this.minLightSection;
            if (aboveIndex < nibbles.length) {
                nibble.extrudeLower(nibbles[aboveIndex]);
            } else {
                nibble.setFull();
            }
        }
        if (nibble.getUpdating(x & 15, y & 15, z & 15) != level
                || !nibble.isInitialisedUpdating()) {
            nibble.set(x & 15, y & 15, z & 15, level);
            this.touchedChunks.add(CoordinateUtils.getChunkKey(x >> 4, z >> 4));
        }
        return true;
    }

    protected final int opacityOf(BlockState state, int x, int y, int z) {
        if (state.isAir()) {
            return 0;
        }
        int cached = ((ExtendedAbstractBlockState) state).getOpacityIfCached();
        if (cached >= 0) {
            return Math.min(15, cached);
        }
        this.scratchPos.set(x, y, z);
        return Math.max(0, Math.min(15, state.getLightBlock(this.world, this.scratchPos)));
    }

    protected final int emissionOf(BlockState state) {
        return this.skylight ? 0 : Math.max(0, Math.min(15, state.getLightEmission()));
    }

    protected final boolean faceBlocked(BlockState from, int fx, int fy, int fz,
                                        BlockState to, int tx, int ty, int tz, Direction dir) {
        boolean fromShaped = ((ExtendedAbstractBlockState) from).isConditionallyFullOpaque();
        boolean toShaped = ((ExtendedAbstractBlockState) to).isConditionallyFullOpaque();
        if (!fromShaped && !toShaped) {
            return false;
        }
        this.scratchPos.set(fx, fy, fz);
        this.scratchPos2.set(tx, ty, tz);
        return Shapes.faceShapeOccludes(
                from.getFaceOcclusionShape(this.world, this.scratchPos, dir),
                to.getFaceOcclusionShape(this.world, this.scratchPos2, dir.getOpposite()));
    }

    /** Light {@code level} at a cell contributes into the neighbour in {@code dir}. */
    protected final int contribution(int level, Direction dir, BlockState destState,
                                     int dx, int dy, int dz) {
        int opacity = opacityOf(destState, dx, dy, dz);
        if (this.skylight && dir == Direction.DOWN && level == 15 && opacity == 0) {
            return 15;
        }
        return level - Math.max(1, opacity);
    }

    // ---- propagation ----

    protected final void queueIncrease(int x, int y, int z) {
        this.increaseQueue.push(BlockPos.asLong(x, y, z), 0);
    }

    protected final void queueDecrease(int x, int y, int z, int oldLevel) {
        this.decreaseQueue.push(BlockPos.asLong(x, y, z), oldLevel);
    }

    protected final void processQueues() {
        processDecrease();
        processIncrease();
    }

    private void processIncrease() {
        while (!this.increaseQueue.isEmpty()) {
            long packed = this.increaseQueue.popPosition();
            this.increaseQueue.popLevel();
            int x = BlockPos.getX(packed);
            int y = BlockPos.getY(packed);
            int z = BlockPos.getZ(packed);
            int level = lightAt(x, y, z);
            if (level <= 0) {
                continue;
            }
            BlockState fromState = blockStateAt(x, y, z);
            for (Direction dir : DIRECTIONS) {
                int nx = x + dir.getStepX();
                int ny = y + dir.getStepY();
                int nz = z + dir.getStepZ();
                if (ny >> 4 < this.minLightSection || ny >> 4 > this.maxLightSection) {
                    continue;
                }
                BlockState destState = blockStateAt(nx, ny, nz);
                int candidate = contribution(level, dir, destState, nx, ny, nz);
                if (candidate <= lightAt(nx, ny, nz)) {
                    continue;
                }
                if (faceBlocked(fromState, x, y, z, destState, nx, ny, nz, dir)) {
                    continue;
                }
                if (setLight(nx, ny, nz, candidate)) {
                    queueIncrease(nx, ny, nz);
                }
            }
        }
    }

    private void processDecrease() {
        while (!this.decreaseQueue.isEmpty()) {
            long packed = this.decreaseQueue.popPosition();
            int oldLevel = this.decreaseQueue.popLevel();
            int x = BlockPos.getX(packed);
            int y = BlockPos.getY(packed);
            int z = BlockPos.getZ(packed);
            if (oldLevel <= 0) {
                continue;
            }
            for (Direction dir : DIRECTIONS) {
                int nx = x + dir.getStepX();
                int ny = y + dir.getStepY();
                int nz = z + dir.getStepZ();
                if (ny >> 4 < this.minLightSection || ny >> 4 > this.maxLightSection) {
                    continue;
                }
                int neighbourLevel = lightAt(nx, ny, nz);
                if (neighbourLevel <= 0) {
                    continue;
                }
                boolean skyColumn = this.skylight && dir == Direction.DOWN
                        && oldLevel == 15 && neighbourLevel == 15
                        && opacityOf(blockStateAt(nx, ny, nz), nx, ny, nz) == 0;
                if (neighbourLevel < oldLevel || skyColumn) {
                    BlockState destState = blockStateAt(nx, ny, nz);
                    int emission = emissionOf(destState);
                    if (setLight(nx, ny, nz, emission)) {
                        queueDecrease(nx, ny, nz, neighbourLevel);
                        if (emission > 0) {
                            queueIncrease(nx, ny, nz);
                        }
                    }
                } else {
                    queueIncrease(nx, ny, nz);
                }
            }
        }
    }

    /** Re-evaluate one cell after its block changed. */
    protected final void checkCell(int x, int y, int z) {
        BlockState state = blockStateAt(x, y, z);
        int target = emissionOf(state);
        for (Direction dir : DIRECTIONS) {
            int nx = x + dir.getStepX();
            int ny = y + dir.getStepY();
            int nz = z + dir.getStepZ();
            int neighbourLevel = lightAt(nx, ny, nz);
            if (neighbourLevel <= 0) {
                continue;
            }
            int candidate = contribution(neighbourLevel, dir.getOpposite(), state, x, y, z);
            if (candidate <= target) {
                continue;
            }
            if (faceBlocked(blockStateAt(nx, ny, nz), nx, ny, nz, state, x, y, z, dir.getOpposite())) {
                continue;
            }
            target = candidate;
        }
        if (this.skylight && (y >> 4) == this.maxLightSection) {
            target = 15;
        }
        int current = lightAt(x, y, z);
        if (target == current) {
            return;
        }
        if (target > current) {
            if (setLight(x, y, z, target)) {
                queueIncrease(x, y, z);
                processIncrease();
            }
        } else {
            int emission = emissionOf(state);
            setLight(x, y, z, emission);
            queueDecrease(x, y, z, current);
            processDecrease();
            if (emission > 0) {
                queueIncrease(x, y, z);
            }
            processIncrease();
        }
    }

    // ---- public operations ----

    public final void blocksChangedInChunk(LightChunkGetter access, int chunkX, int chunkZ,
                                           Set<BlockPos> positions) {
        setupCaches(access, chunkX, chunkZ);
        try {
            for (BlockPos pos : positions) {
                checkCell(pos.getX(), pos.getY(), pos.getZ());
            }
        } finally {
            destroyCaches();
        }
    }

    public final void checkChunkEdges(LightChunkGetter access, int chunkX, int chunkZ) {
        setupCaches(access, chunkX, chunkZ);
        try {
            checkEdgesInternal(chunkX, chunkZ, this.minLightSection, this.maxLightSection);
        } finally {
            destroyCaches();
        }
    }

    public final void checkChunkEdges(LightChunkGetter access, int chunkX, int chunkZ,
                                      ShortCollection sections) {
        setupCaches(access, chunkX, chunkZ);
        try {
            ShortIterator it = sections.iterator();
            while (it.hasNext()) {
                int sectionY = it.nextShort();
                checkEdgesInternal(chunkX, chunkZ, sectionY, sectionY);
            }
        } finally {
            destroyCaches();
        }
    }

    private void checkEdgesInternal(int chunkX, int chunkZ, int fromSection, int toSection) {
        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;
        int minY = Math.max(fromSection, this.minLightSection) << 4;
        int maxY = (Math.min(toSection, this.maxLightSection) << 4) + 15;
        for (int y = minY; y <= maxY; ++y) {
            for (int i = 0; i < 16; ++i) {
                checkCell(baseX + i, y, baseZ);
                checkCell(baseX + i, y, baseZ + 15);
                checkCell(baseX, y, baseZ + i);
                checkCell(baseX + 15, y, baseZ + i);
                checkCell(baseX + i, y, baseZ - 1);
                checkCell(baseX + i, y, baseZ + 16);
                checkCell(baseX - 1, y, baseZ + i);
                checkCell(baseX + 16, y, baseZ + i);
            }
        }
    }

    public final void handleEmptySectionChanges(LightChunkGetter access, int chunkX, int chunkZ,
                                                Boolean[] emptinessChanges) {
        ChunkAccess chunk = access == null ? null : (ChunkAccess) access.getChunkForLighting(chunkX, chunkZ);
        if (chunk != null) {
            forceHandleEmptySectionChanges(access, chunk, emptinessChanges);
        }
    }

    public final void forceHandleEmptySectionChanges(LightChunkGetter access, ChunkAccess chunk,
                                                     Boolean[] emptinessChanges) {
        boolean[] map = ensureEmptiness(chunk);
        boolean changed = false;
        if (emptinessChanges != null) {
            for (int i = 0; i < emptinessChanges.length && i < chunk.getSections().length; ++i) {
                if (emptinessChanges[i] == null) {
                    continue;
                }
                int index = (this.minSection + i) - this.minLightSection;
                if (map[index] != emptinessChanges[i]) {
                    map[index] = emptinessChanges[i];
                    changed = true;
                }
            }
        }
        if (changed && chunk.isLightCorrect()) {
            light(access, chunk, null);
        }
    }

    public final void light(LightChunkGetter access, ChunkAccess chunk, Boolean[] emptySections) {
        ChunkPos pos = chunk.getPos();
        setupCaches(access, pos.x, pos.z);
        cacheChunk(chunk);
        this.forcedChunkKey = CoordinateUtils.getChunkKey(pos.x, pos.z);
        try {
            boolean[] map = ensureEmptiness(chunk);
            if (emptySections != null) {
                for (int i = 0; i < emptySections.length && i < chunk.getSections().length; ++i) {
                    if (emptySections[i] != null) {
                        map[(this.minSection + i) - this.minLightSection] = emptySections[i];
                    }
                }
            } else {
                boolean[] fresh = emptinessMapFor(chunk, this.world);
                System.arraycopy(fresh, 0, map, 0, Math.min(fresh.length, map.length));
            }
            lightChunkInternal(chunk);
            checkEdgesInternal(pos.x, pos.z, this.minLightSection, this.maxLightSection);
        } finally {
            this.forcedChunkKey = Long.MIN_VALUE;
            destroyCaches();
        }
    }

    protected abstract void lightChunkInternal(ChunkAccess chunk);

    public final void relightChunks(LightChunkGetter access, Set<ChunkPos> chunks,
                                    Consumer<ChunkPos> chunkCallback,
                                    Consumer<ChunkPos> sectionCallback) {
        for (ChunkPos pos : chunks) {
            ChunkAccess chunk = access == null ? null : (ChunkAccess) access.getChunkForLighting(pos.x, pos.z);
            if (chunk != null) {
                light(access, chunk, null);
            }
            if (sectionCallback != null) {
                sectionCallback.accept(pos);
            }
            if (chunkCallback != null) {
                chunkCallback.accept(pos);
            }
        }
    }

    /** Growable ring buffer of (packed position, level) work items. */
    protected static final class WorkQueue {
        private long[] positions = new long[1024];
        private byte[] levels = new byte[1024];
        private int head;
        private int tail;
        private int size;
        private int lastLevel;

        void push(long position, int level) {
            if (this.size == this.positions.length) {
                grow();
            }
            this.positions[this.tail] = position;
            this.levels[this.tail] = (byte) level;
            this.tail = (this.tail + 1) & (this.positions.length - 1);
            ++this.size;
        }

        private void grow() {
            int newLength = this.positions.length << 1;
            long[] newPositions = new long[newLength];
            byte[] newLevels = new byte[newLength];
            for (int i = 0; i < this.size; ++i) {
                int from = (this.head + i) & (this.positions.length - 1);
                newPositions[i] = this.positions[from];
                newLevels[i] = this.levels[from];
            }
            this.positions = newPositions;
            this.levels = newLevels;
            this.head = 0;
            this.tail = this.size;
        }

        boolean isEmpty() {
            return this.size == 0;
        }

        long popPosition() {
            long position = this.positions[this.head];
            this.lastLevel = this.levels[this.head];
            this.head = (this.head + 1) & (this.positions.length - 1);
            --this.size;
            return position;
        }

        int popLevel() {
            return this.lastLevel;
        }

        void clear() {
            this.head = 0;
            this.tail = 0;
            this.size = 0;
        }
    }
}
