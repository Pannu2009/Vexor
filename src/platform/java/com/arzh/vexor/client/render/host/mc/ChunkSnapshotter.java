package com.arzh.vexor.client.render.host.mc;

/*
 * COMPILE-UNVERIFIED — lane 8 platform adapter sketch.
 *
 * This file lives in the separate src/platform source root, excluded from
 * the pure-Java compile. It has NOT been compiled against Minecraft
 * 1.21.1 / NeoForge 21.1.x jars and has NOT run in game. Every Minecraft /
 * NeoForge API signature that could not be checked against real mappings
 * is marked with a numbered "// VERIFY V-nn" comment; docs/PLATFORM.md and
 * lanes/lane8-platform.md list them all. Host-side types
 * (host.snapshot.*) are coded against the lane-1 shapes as landed.
 *
 * Original code written for VEXOR. Standard Minecraft/NeoForge API names
 * only; no third-party renderer code, names, or constants.
 */

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.host.snapshot.ArraySectionData;
import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;

import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Freezes one 16x16x16 section plus its one-cell border ring (18x18x18,
 * local coordinates -1..16 on each axis) into an immutable
 * {@link ArraySectionData} a worker-thread mesher can read without
 * touching the world.
 *
 * <h2>Threading</h2>
 * Call only on the client thread that owns the {@link ClientLevel}
 * (render/main thread). The returned snapshot is immutable and safe to
 * hand to bake workers; this class itself keeps no state between calls
 * except the supplied {@link BlockColors}.
 *
 * <h2>Border ring</h2>
 * The 27 neighbouring sections (the section itself plus face/edge/corner
 * neighbours) are resolved once into a small cache, then every cell —
 * interior and border alike — is read from whichever cached section owns
 * it. A border position whose chunk is not loaded, or whose section is
 * outside the build height, becomes plain {@link CellView#air()}
 * (light 0/0): the mesher then treats the section edge as open, which is
 * the fail-open choice — a missing neighbour must never hide faces.
 * When that neighbour later loads, the section must be re-dirtied by the
 * caller (see the mixin/event plan in docs/PLATFORM.md); this class does
 * not watch chunk loads.
 *
 * <h2>Block state to {@link CellKind} mapping</h2>
 * Applied in this exact order; first match wins:
 * <table>
 *   <caption>Mapping table</caption>
 *   <tr><th>Condition</th><th>Kind</th><th>Notes</th></tr>
 *   <tr><td>{@code state.isAir()} and fluid empty</td><td>AIR</td>
 *       <td>stateId 0; light still sampled (light lives in air)</td></tr>
 *   <tr><td>fluid non-empty and (render shape INVISIBLE or block is a
 *       liquid block)</td><td>FLUID</td>
 *       <td>plain water/lava; height in eighths, see below</td></tr>
 *   <tr><td>render shape INVISIBLE, no fluid</td><td>AIR</td>
 *       <td>barrier / structure void / light block: no geometry, never
 *       occludes; real stateId is preserved so nothing is silently
 *       rewritten to air</td></tr>
 *   <tr><td>chunk render type is translucent or tripwire</td>
 *       <td>TRANSLUCENT</td><td>glass, ice, stained glass</td></tr>
 *   <tr><td>chunk render type is cutout or cutout-mipped</td>
 *       <td>CUTOUT</td><td>leaves, plants, grates</td></tr>
 *   <tr><td>anything else (solid render type, entity-animated render
 *       shape, unknown render type)</td><td>FULL_OPAQUE</td>
 *       <td>partial shapes (slabs, stairs) land here too — CellKind has
 *       no partial class, so {@code fullCube=false} is what stops the
 *       mesher culling neighbour faces against them. Entity-animated
 *       blocks (chests, beds) also land here with fullCube=false; their
 *       geometry comes from block-entity rendering, not the mesher, and
 *       is a known gap, not silently claimed handled.</td></tr>
 * </table>
 *
 * <p>Waterlogged partial blocks (fluid present but a real model) follow
 * the model rows above, not FLUID, and their fluid height is still
 * recorded on the cell so a mesher that wants the fluid surface can find
 * it. Whether the mesher emits that surface is lane 2/3's decision.
 *
 * <h2>fullCube</h2>
 * {@code true} only when kind is FULL_OPAQUE <em>and</em> the collision
 * shape fills the block <em>and</em> the state can occlude. Leaves and
 * glass can have full collision shapes but are CUTOUT/TRANSLUCENT, so
 * they never hide a neighbour face. This matches
 * {@link CellView#hidesNeighbourFace()}.
 *
 * <h2>Fluid height</h2>
 * Eighths of a block, 0..8. A source fluid is 8. Flowing fluid uses its
 * amount (1..8). {@code FluidState.getHeight(...)} is deliberately not
 * used: a source's surface height is 8/9 of a block, which would round
 * to 7 eighths and make every lake surface sit one step low.
 *
 * <h2>Light</h2>
 * Block and sky light are sampled at the cell's own position. Light
 * inside a solid cell is usually 0; that is correct, not a bug — a
 * mesher lighting a face samples the cell in front of the face, which is
 * exactly why air cells and the border ring carry light too.
 *
 * <h2>Tint</h2>
 * One tint per cell: {@link BlockColors} at tint index 0, with -1
 * ("no tint provider") mapped to {@link CellView#NO_TINT} and alpha
 * forced opaque. Water cells with no block tint fall back to the biome
 * water colour. Multi-tint models lose their extra tint slots at this
 * seam by design of CellView; {@link ModelQuadAdapter} resolves tint
 * per quad (by the quad's own tint index) so model geometry does not
 * lose it. Biome-border blending is whatever the biome colour helpers
 * already do; the user's biome-blend setting is not re-applied here.
 */
public final class ChunkSnapshotter {

    private final BlockColors blockColors;

    /**
     * @param blockColors the client's block colour registry, e.g. from
     *                    {@code Minecraft.getInstance().getBlockColors()}
     *                    // VERIFY V-01: Minecraft.getBlockColors() exists
     *                    // with that name/return type in 1.21.1.
     */
    public ChunkSnapshotter(BlockColors blockColors) {
        this.blockColors = Objects.requireNonNull(blockColors, "blockColors");
    }

    /** Snapshot that is never cancelled. */
    public ArraySectionData snapshot(ClientLevel level, SectionAddress address) {
        return snapshot(level, address, () -> false);
    }

    /**
     * Snapshot whose {@link SectionData#cancelled()} follows
     * {@code cancelled} live (typically the bake ticket's state).
     */
    public ArraySectionData snapshot(ClientLevel level, SectionAddress address,
                                     BooleanSupplier cancelled) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(cancelled, "cancelled");

        SectionCache sections = new SectionCache(level, address);
        ArraySectionData.SectionBuilder builder = ArraySectionData.builder();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // VERIFY V-02: BlockPos.MutableBlockPos with set(int,int,int)
        // returning the mutable pos, usable wherever a BlockPos is taken.

        int originX = address.originBlockX();
        int originY = address.originBlockY();
        int originZ = address.originBlockZ();

        for (int y = SectionData.MIN; y <= SectionData.MAX; y++) {
            for (int z = SectionData.MIN; z <= SectionData.MAX; z++) {
                for (int x = SectionData.MIN; x <= SectionData.MAX; x++) {
                    int worldX = originX + x;
                    int worldY = originY + y;
                    int worldZ = originZ + z;
                    pos.set(worldX, worldY, worldZ);
                    BlockState state = sections.stateAt(worldX, worldY, worldZ);
                    if (state == null) {
                        // Unloaded neighbour chunk or outside build height.
                        builder.set(x, y, z, CellView.air());
                    } else {
                        builder.set(x, y, z, cellFor(level, pos, state));
                    }
                }
            }
        }
        return builder.build(address, cancelled);
    }

    /** Classify one loaded cell. Package-private for adapter tests. */
    CellView cellFor(ClientLevel level, BlockPos pos, BlockState state) {
        FluidState fluid = state.getFluidState();
        // VERIFY V-03: BlockState.getFluidState() returns FluidState;
        // FluidState.isEmpty() / isSource() / getAmount() (1..8) exist.
        boolean hasFluid = !fluid.isEmpty();
        int fluidEighths = hasFluid ? fluidHeightEighths(fluid) : 0;

        int blockLight = clampLight(level.getBrightness(LightLayer.BLOCK, pos));
        int skyLight = clampLight(level.getBrightness(LightLayer.SKY, pos));
        // VERIFY V-04: Level.getBrightness(LightLayer, BlockPos) returns
        // the 0..15 light level. Alternative if absent: level light
        // engine layer listeners. Also verify LightLayer.BLOCK/SKY names.

        if (state.isAir() && !hasFluid) {
            // VERIFY V-05: BlockState.isAir().
            return CellView.air(blockLight, skyLight);
        }

        int stateId = Block.getId(state);
        // VERIFY V-06: Block.getId(BlockState) returns the global block
        // state id and air is 0 (CellView's convention). If the id space
        // differs, stateId is still opaque to the mesher, but the model
        // adapter that maps ids back to states must use the same space.

        RenderShape shape = state.getRenderShape();
        // VERIFY V-07: BlockState.getRenderShape() returns RenderShape
        // with MODEL / ENTITYBLOCK_ANIMATED / INVISIBLE constants.

        if (hasFluid && (shape == RenderShape.INVISIBLE
                || state.getBlock() instanceof LiquidBlock)) {
            // VERIFY V-08: LiquidBlock is the vanilla liquid block class
            // (net.minecraft.world.level.block.LiquidBlock) and
            // BlockState.getBlock() exists.
            int tint = tintFor(level, pos, state, true);
            return new CellView(CellKind.FLUID, stateId, fluidEighths,
                    blockLight, skyLight, tint, false);
        }

        if (shape == RenderShape.INVISIBLE) {
            // No geometry and never occludes, but keep the real state id.
            return new CellView(CellKind.AIR, stateId, fluidEighths,
                    blockLight, skyLight, CellView.NO_TINT, false);
        }

        CellKind kind = kindForRenderType(state);
        boolean fullCube = kind == CellKind.FULL_OPAQUE
                && state.isCollisionShapeFullBlock(level, pos)
                && state.canOcclude();
        // VERIFY V-09: BlockState.isCollisionShapeFullBlock(BlockGetter,
        // BlockPos) and canOcclude() exist with those names in 1.21.1
        // (canOcclude may be isSolidRender-era naming; check mappings).
        int tint = tintFor(level, pos, state, hasFluid);
        return new CellView(kind, stateId, fluidEighths,
                blockLight, skyLight, tint, fullCube);
    }

    /**
     * Render-type half of the mapping table. Unknown render types fall
     * back to FULL_OPAQUE: wrong-but-visible beats invisible geometry,
     * and fullCube still gates face culling.
     */
    static CellKind kindForRenderType(BlockState state) {
        RenderType type = ItemBlockRenderTypes.getChunkRenderType(state);
        // VERIFY V-10: ItemBlockRenderTypes.getChunkRenderType(BlockState)
        // returns the chunk RenderType in 1.21.1 (NeoForge may route this
        // through a model/render-type API instead; if so, only this
        // method changes).
        if (type == RenderType.translucent() || type == RenderType.tripwire()) {
            // VERIFY V-11: RenderType.translucent() / tripwire() /
            // cutout() / cutoutMipped() / solid() factory names, and
            // that identity comparison against getChunkRenderType's
            // result is valid (singletons). If not singletons, compare
            // by name/registry id instead.
            return CellKind.TRANSLUCENT;
        }
        if (type == RenderType.cutout() || type == RenderType.cutoutMipped()) {
            return CellKind.CUTOUT;
        }
        return CellKind.FULL_OPAQUE;
    }

    static int fluidHeightEighths(FluidState fluid) {
        if (fluid.isSource()) {
            return 8;
        }
        return Math.max(0, Math.min(8, fluid.getAmount()));
    }

    private int tintFor(ClientLevel level, BlockPos pos, BlockState state,
                        boolean waterFallback) {
        int tint = blockColors.getColor(state, level, pos, 0);
        // VERIFY V-12: BlockColors.getColor(BlockState, BlockAndTintGetter,
        // BlockPos, int tintIndex) returns packed colour or -1 when the
        // block has no tint provider for that index; ClientLevel is a
        // BlockAndTintGetter. Confirm -1 (not 0xFFFFFFFF) is the
        // no-provider value.
        if (tint == -1 && waterFallback) {
            tint = BiomeColors.getAverageWaterColor(level, pos);
            // VERIFY V-13: BiomeColors.getAverageWaterColor(
            // BlockAndTintGetter, BlockPos) exists; likewise
            // getAverageGrassColor / getAverageFoliageColor if a future
            // fallback needs them (grass/foliage normally arrive via
            // BlockColors providers). Confirm whether these helpers
            // already blend across biome borders and which blend radius
            // they use.
        }
        if (tint == -1) {
            return CellView.NO_TINT;
        }
        // Tint is a colour multiplier; alpha is not meaningful here.
        return 0xFF000000 | (tint & 0x00FFFFFF);
    }

    private static int clampLight(int level) {
        return Math.max(0, Math.min(15, level));
    }

    /**
     * The 27 sections around the target, resolved once. A null slot means
     * "chunk not loaded or section outside build height" and reads as
     * air at the call site.
     */
    private static final class SectionCache {
        private final LevelChunkSection[] sections = new LevelChunkSection[27];
        private final int baseSectionX;
        private final int baseSectionY;
        private final int baseSectionZ;

        SectionCache(ClientLevel level, SectionAddress address) {
            this.baseSectionX = address.sx() - 1;
            this.baseSectionY = address.sy() - 1;
            this.baseSectionZ = address.sz() - 1;
            for (int dy = 0; dy < 3; dy++) {
                for (int dz = 0; dz < 3; dz++) {
                    for (int dx = 0; dx < 3; dx++) {
                        sections[(dy * 3 + dz) * 3 + dx] = resolve(level,
                                baseSectionX + dx,
                                baseSectionY + dy,
                                baseSectionZ + dz);
                    }
                }
            }
        }

        private static LevelChunkSection resolve(ClientLevel level,
                                                 int sectionX, int sectionY,
                                                 int sectionZ) {
            int index = level.getSectionIndexFromSectionY(sectionY);
            // VERIFY V-14: LevelHeightAccessor.getSectionIndexFromSectionY
            // (int) and getSectionsCount() exist on ClientLevel; index
            // outside 0..getSectionsCount()-1 means outside build height.
            if (index < 0 || index >= level.getSectionsCount()) {
                return null;
            }
            LevelChunk chunk = level.getChunkSource().getChunk(sectionX, sectionZ, false);
            // VERIFY V-15: ClientLevel.getChunkSource() returns the client
            // chunk cache; getChunk(int chunkX, int chunkZ, boolean
            // requireLoad) returns LevelChunk or null when not loaded
            // and requireLoad is false (must NOT force-load / generate).
            if (chunk == null) {
                return null;
            }
            return chunk.getSection(index);
            // VERIFY V-16: LevelChunk.getSection(int index) returns
            // LevelChunkSection (never null for a valid index, possibly
            // an all-air section).
        }

        /** State at a world position, or null if its section is absent. */
        BlockState stateAt(int worldX, int worldY, int worldZ) {
            int sectionX = worldX >> 4;
            int sectionY = worldY >> 4;
            int sectionZ = worldZ >> 4;
            int dx = sectionX - baseSectionX;
            int dy = sectionY - baseSectionY;
            int dz = sectionZ - baseSectionZ;
            if (dx < 0 || dx > 2 || dy < 0 || dy > 2 || dz < 0 || dz > 2) {
                return null; // cannot happen for -1..16, kept fail-open
            }
            LevelChunkSection section = sections[(dy * 3 + dz) * 3 + dx];
            if (section == null) {
                return null;
            }
            return section.getBlockState(worldX & 15, worldY & 15, worldZ & 15);
            // VERIFY V-17: LevelChunkSection.getBlockState(int,int,int)
            // takes section-local 0..15 coordinates.
        }
    }
}
