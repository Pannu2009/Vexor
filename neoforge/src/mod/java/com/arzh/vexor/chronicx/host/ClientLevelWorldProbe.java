package com.arzh.vexor.chronicx.host;

import com.arzh.vexor.chronicx.meshing.BakedModel;
import com.arzh.vexor.chronicx.meshing.BakedQuad;
import com.arzh.vexor.chronicx.meshing.Direction;
import com.arzh.vexor.chronicx.meshing.FluidState;
import com.arzh.vexor.chronicx.meshing.LightSample;
import com.arzh.vexor.chronicx.meshing.ModelLayer;
import com.arzh.vexor.chronicx.meshing.VoxelType;
import com.arzh.vexor.chronicx.pipeline.CellSample;
import com.arzh.vexor.chronicx.pipeline.SectionCoord;
import com.arzh.vexor.chronicx.pipeline.WorldProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * {@link WorldProbe} over a live {@link ClientLevel}: the only place in
 * the ChronicX host lane that reads game state for meshing.
 *
 * <p>Per cell it produces the game-free {@link CellSample} the pipeline
 * snapshots: voxel classification, converted baked model, occlusion,
 * block/sky light, and fluid. Model conversion is cached per
 * {@link BlockState} (block states are canonical instances), so the
 * 18^3-cell snapshot of a section is mostly cache hits plus light reads.
 *
 * <p>Known observe-mode limits, deliberate and documented rather than
 * hidden:
 * <ul>
 *   <li>Model variants are picked with a fixed seed, not the per-position
 *       seed vanilla uses, so variant rotation/choice will not match
 *       vanilla exactly yet. The cache is what makes capture cheap; a
 *       position-seeded variant lane can replace it later.</li>
 *   <li>NeoForge model data / per-render-type model quads are not read;
 *       the vanilla {@code getQuads(state, side, random)} surface is used
 *       and the layer comes from the block's chunk render type.</li>
 *   <li>Sprite ids are probe-local integers keyed by texture name
 *       ({@link #spriteKeys()}); the draw lane resolves them against the
 *       block atlas. Fluid still/flow textures join the same key space.</li>
 * </ul>
 *
 * <p>Main/render thread only. One probe per level instance; discard it
 * when the level changes so caches cannot leak across dimensions.
 *
 * <p>Author: ChronicX host wiring lane A, 2026-12-28. Own code, written
 * from the public Minecraft/NeoForge client API surface.
 */
public final class ClientLevelWorldProbe implements WorldProbe {

    /** Fixed variant seed; see class doc. */
    private static final long MODEL_SEED = 42L;

    private static final LightSample[] LIGHT_CACHE = new LightSample[16 * 16];

    static {
        for (int block = 0; block < 16; block++) {
            for (int sky = 0; sky < 16; sky++) {
                LIGHT_CACHE[block * 16 + sky] = new LightSample(block, sky);
            }
        }
    }

    /** Per-state conversion result; light and fluid flow vary per cell. */
    private record Template(VoxelType voxel, BakedModel model, boolean occludes) {
    }

    private final ClientLevel level;
    private final BlockRenderDispatcher blockRenderer;
    private final BlockColors blockColors;

    private final Map<BlockState, Template> templates = new HashMap<>();
    private final Map<String, Integer> spriteIds = new HashMap<>();
    private final Map<Integer, String> spriteKeys = new HashMap<>();

    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos tintPos = new BlockPos.MutableBlockPos();

    // Last sampled cell, so the extractor's tint reads right after a
    // sample do not re-read the block state.
    private int lastX, lastY, lastZ;
    private BlockState lastState;

    public ClientLevelWorldProbe(ClientLevel level) {
        this(level,
                Minecraft.getInstance().getBlockRenderer(),
                Minecraft.getInstance().getBlockColors());
    }

    public ClientLevelWorldProbe(ClientLevel level,
                                 BlockRenderDispatcher blockRenderer,
                                 BlockColors blockColors) {
        this.level = Objects.requireNonNull(level, "level");
        this.blockRenderer = Objects.requireNonNull(blockRenderer, "blockRenderer");
        this.blockColors = Objects.requireNonNull(blockColors, "blockColors");
    }

    public ClientLevel level() {
        return level;
    }

    /** Sprite id -> texture key ("block:&lt;name&gt;" / "fluid:&lt;name&gt;"). */
    public Map<Integer, String> spriteKeys() {
        return Map.copyOf(spriteKeys);
    }

    public int cachedTemplates() {
        return templates.size();
    }

    @Override
    public boolean isSectionLoaded(SectionCoord section) {
        if (section.y() < level.getMinSection() || section.y() >= level.getMaxSection()) {
            return false;
        }
        return level.hasChunk(section.x(), section.z());
    }

    @Override
    public CellSample sample(int worldX, int worldY, int worldZ) {
        if (level.isOutsideBuildHeight(worldY)) {
            lastState = null;
            return CellSample.AIR;
        }
        pos.set(worldX, worldY, worldZ);
        BlockState state = level.getBlockState(pos);
        lastX = worldX;
        lastY = worldY;
        lastZ = worldZ;
        lastState = state;

        LightSample light = LIGHT_CACHE[
                clampLight(level.getBrightness(LightLayer.BLOCK, pos)) * 16
                        + clampLight(level.getBrightness(LightLayer.SKY, pos))];

        net.minecraft.world.level.material.FluidState fluid = state.getFluidState();
        boolean hasFluid = !fluid.isEmpty();
        if (state.isAir() && !hasFluid) {
            return new CellSample(VoxelType.AIR, null, false, light, null);
        }

        Template template = templates.computeIfAbsent(state, this::convertState);
        FluidState chronicFluid = hasFluid ? convertFluid(fluid, worldX, worldY, worldZ) : null;
        VoxelType voxel = template.voxel();
        if (voxel == VoxelType.AIR && chronicFluid != null) {
            // Fluid in an otherwise air/invisible cell (e.g. waterlogged
            // shapes handled by the model, plain fluid blocks land here).
            voxel = chronicFluid.layer() == ModelLayer.TRANSLUCENT
                    ? VoxelType.TRANSLUCENT : VoxelType.OPAQUE;
        }
        return new CellSample(voxel, template.model(), template.occludes(), light, chronicFluid);
    }

    @Override
    public int tintArgb(int worldX, int worldY, int worldZ, int tintIndex) {
        if (tintIndex < 0) {
            return 0xFFFFFFFF;
        }
        BlockState state;
        if (lastState != null && worldX == lastX && worldY == lastY && worldZ == lastZ) {
            state = lastState;
            tintPos.set(worldX, worldY, worldZ);
        } else {
            if (level.isOutsideBuildHeight(worldY)) {
                return 0xFFFFFFFF;
            }
            tintPos.set(worldX, worldY, worldZ);
            state = level.getBlockState(tintPos);
        }
        int color = blockColors.getColor(state, level, tintPos, tintIndex);
        if (color == -1) {
            return 0xFFFFFFFF;
        }
        // Block colour providers historically return RGB; force opaque
        // alpha when none was supplied.
        if ((color & 0xFF000000) == 0) {
            color |= 0xFF000000;
        }
        return color;
    }

    // -- conversion --------------------------------------------------------

    private Template convertState(BlockState state) {
        boolean occludes = state.canOcclude()
                && state.isSolidRender(level, BlockPos.ZERO);
        if (state.getRenderShape() != RenderShape.MODEL) {
            // Air, invisible, and block-entity-rendered blocks emit no
            // terrain model here; fluid (if any) is added per cell.
            VoxelType voxel = state.isAir() ? VoxelType.AIR : VoxelType.OPAQUE;
            return new Template(voxel, null, occludes);
        }
        ModelLayer layer = layerFor(state);
        net.minecraft.client.resources.model.BakedModel model =
                blockRenderer.getBlockModel(state);
        BakedModel.Builder builder = new BakedModel.Builder();
        RandomSource random = RandomSource.create(MODEL_SEED);
        // Unculled quads first, then each face's culled quads with their
        // cull direction recorded for the mesher.
        addQuads(builder, model.getQuads(state, null, random), null, layer);
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
            random.setSeed(MODEL_SEED);
            addQuads(builder, model.getQuads(state, side, random), directionOf(side), layer);
        }
        BakedModel converted = builder.build();
        VoxelType voxel = layer == ModelLayer.TRANSLUCENT
                ? VoxelType.TRANSLUCENT : VoxelType.OPAQUE;
        return new Template(voxel, converted.isEmpty() ? null : converted, occludes);
    }

    private void addQuads(BakedModel.Builder builder,
                          List<net.minecraft.client.renderer.block.model.BakedQuad> quads,
                          Direction cullDirection, ModelLayer layer) {
        for (net.minecraft.client.renderer.block.model.BakedQuad quad : quads) {
            builder.add(convertQuad(quad, cullDirection, layer));
        }
    }

    private BakedQuad convertQuad(net.minecraft.client.renderer.block.model.BakedQuad quad,
                                  Direction cullDirection, ModelLayer layer) {
        int[] vertices = quad.getVertices();
        TextureAtlasSprite sprite = quad.getSprite();
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        float uSpan = u1 - u0, vSpan = v1 - v0;

        float[] positions = new float[4 * 3];
        float[] uvs = new float[4 * 2];
        // Vanilla block vertex layout: 8 ints per vertex
        // (x, y, z, colour, u, v, light, normal), floats bit-packed.
        for (int i = 0; i < 4; i++) {
            int base = i * 8;
            positions[i * 3] = Float.intBitsToFloat(vertices[base]);
            positions[i * 3 + 1] = Float.intBitsToFloat(vertices[base + 1]);
            positions[i * 3 + 2] = Float.intBitsToFloat(vertices[base + 2]);
            float u = Float.intBitsToFloat(vertices[base + 4]);
            float v = Float.intBitsToFloat(vertices[base + 5]);
            // Atlas UV -> sprite-local 0..1, which is what the mesher
            // and shader packer expect.
            uvs[i * 2] = uSpan == 0.0f ? 0.0f : (u - u0) / uSpan;
            uvs[i * 2 + 1] = vSpan == 0.0f ? 0.0f : (v - v0) / vSpan;
        }
        return new BakedQuad.Builder()
                .positions(positions)
                .uvs(uvs)
                .spriteId(spriteId("block:" + sprite.contents().name()))
                .tintIndex(quad.getTintIndex())
                .cullDirection(cullDirection)
                .normalDirection(directionOf(quad.getDirection()))
                .shade(quad.isShade())
                .layer(layer)
                .build();
    }

    private FluidState convertFluid(net.minecraft.world.level.material.FluidState fluid,
                                    int worldX, int worldY, int worldZ) {
        int kindId = Math.max(0, BuiltInRegistries.FLUID.getId(fluid.getType()));
        int amount = Math.max(1, Math.min(8, fluid.getAmount()));
        boolean emissive = fluid.getFluidType().getLightLevel() > 0;

        pos.set(worldX, worldY, worldZ);
        Vec3 flow = fluid.getFlow(level, pos);
        boolean falling = !fluid.isSource()
                && !level.isOutsideBuildHeight(worldY + 1)
                && level.getFluidState(pos.set(worldX, worldY + 1, worldZ)).getType()
                        == fluid.getType();

        IClientFluidTypeExtensions extensions = IClientFluidTypeExtensions.of(fluid);
        ResourceLocation still = extensions.getStillTexture();
        ResourceLocation flowing = extensions.getFlowingTexture();
        return new FluidState.Builder()
                .kindId(kindId)
                .amount(amount)
                .falling(falling)
                .flow((float) flow.x, (float) flow.z)
                .sprites(spriteId("fluid:" + still), spriteId("fluid:" + flowing))
                .layer(emissive ? ModelLayer.OPAQUE : ModelLayer.TRANSLUCENT)
                .emissive(emissive)
                .tintIndex(emissive ? -1 : 0)
                .build();
    }

    private int spriteId(String key) {
        Integer existing = spriteIds.get(key);
        if (existing != null) {
            return existing;
        }
        int id = spriteIds.size();
        spriteIds.put(key, id);
        spriteKeys.put(id, key);
        return id;
    }

    private static ModelLayer layerFor(BlockState state) {
        RenderType type = ItemBlockRenderTypes.getChunkRenderType(state);
        if (type == RenderType.translucent() || type == RenderType.tripwire()) {
            return ModelLayer.TRANSLUCENT;
        }
        if (type == RenderType.cutout() || type == RenderType.cutoutMipped()) {
            return ModelLayer.CUTOUT;
        }
        return ModelLayer.OPAQUE;
    }

    private static Direction directionOf(net.minecraft.core.Direction side) {
        return switch (side) {
            case DOWN -> Direction.NEG_Y;
            case UP -> Direction.POS_Y;
            case NORTH -> Direction.NEG_Z;
            case SOUTH -> Direction.POS_Z;
            case WEST -> Direction.NEG_X;
            case EAST -> Direction.POS_X;
        };
    }

    private static int clampLight(int value) {
        return Math.max(0, Math.min(15, value));
    }
}
