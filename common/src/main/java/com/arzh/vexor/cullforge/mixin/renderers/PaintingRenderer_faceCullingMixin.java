package com.arzh.vexor.cullforge.mixin.renderers;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.utils.CullingUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.PaintingRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.decoration.Painting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PaintingRenderer.class)
public abstract class PaintingRenderer_faceCullingMixin {

    @Unique
    private static final float cullforge$HALF_THICKNESS = 0.03125F;

    @Shadow
    protected abstract void vertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float y, float u,
                                   float v, float z, int normalX, int normalY, int normalZ, int packedLight);

    /** One quad: four corners, each {x, y, u, v, z}, sharing a normal and light value. */
    @Unique
    private void cullforge$quad(PoseStack.Pose pose, VertexConsumer consumer, float[][] corners,
                                int normalX, int normalY, int normalZ, int light) {
        for (float[] corner : corners) {
            vertex(pose, consumer, corner[0], corner[1], corner[2], corner[3], corner[4],
                    normalX, normalY, normalZ, light);
        }
    }

    @Inject(method = "renderPainting", at = @At("HEAD"), cancellable = true)
    private void cullforge$renderTiles(PoseStack poseStack, VertexConsumer consumer, Painting painting,
                                       int width, int height, TextureAtlasSprite variant,
                                       TextureAtlasSprite backSprite, CallbackInfo ci) {
        if (!CullForge.CONFIG.paintingCulling) {
            return;
        }
        PoseStack.Pose pose = poseStack.last();
        float originX = (float) (-width) / 2.0F;
        float originY = (float) (-height) / 2.0F;
        float backU0 = backSprite.getU0();
        float backU1 = backSprite.getU1();
        float backV0 = backSprite.getV0();
        float backV1 = backSprite.getV1();
        float edgeV = backSprite.getV(0.0625F);
        float edgeU = backSprite.getU(0.0625F);
        double invWidth = 1.0 / (double) width;
        double invHeight = 1.0 / (double) height;
        Direction facing = painting.getDirection();
        float front = -cullforge$HALF_THICKNESS;
        float back = cullforge$HALF_THICKNESS;

        for (int tileX = 0; tileX < width; tileX++) {
            for (int tileY = 0; tileY < height; tileY++) {
                float x1 = originX + (float) tileX;
                float x2 = originX + (float) (tileX + 1);
                float y1 = originY + (float) tileY;
                float y2 = originY + (float) (tileY + 1);
                float midX = (x1 + x2) / 2.0F;
                float midY = (y1 + y2) / 2.0F;

                int blockX = painting.getBlockX();
                int blockY = Mth.floor(painting.getY() + (double) midY);
                int blockZ = painting.getBlockZ();
                switch (facing) {
                    case NORTH -> blockX = Mth.floor(painting.getX() + (double) midX);
                    case SOUTH -> blockX = Mth.floor(painting.getX() - (double) midX);
                    case WEST -> blockZ = Mth.floor(painting.getZ() - (double) midX);
                    case EAST -> blockZ = Mth.floor(painting.getZ() + (double) midX);
                    default -> {
                    }
                }
                BlockPos tilePos = new BlockPos(blockX, blockY, blockZ);
                int light = LevelRenderer.getLightColor(painting.level(), tilePos);

                float uLeft = variant.getU((float) (invWidth * (double) (width - tileX)));
                float uRight = variant.getU((float) (invWidth * (double) (width - (tileX + 1))));
                float vBottom = variant.getV((float) (invHeight * (double) (height - tileY)));
                float vTop = variant.getV((float) (invHeight * (double) (height - (tileY + 1))));

                cullforge$quad(pose, consumer, new float[][]{
                        {x2, y1, uRight, vBottom, front},
                        {x1, y1, uLeft, vBottom, front},
                        {x1, y2, uLeft, vTop, front},
                        {x2, y2, uRight, vTop, front}}, 0, 0, -1, light);

                if (!CullingUtils.shouldCullPaintingBack(tilePos, facing)) {
                    cullforge$quad(pose, consumer, new float[][]{
                            {x2, y2, backU1, backV0, back},
                            {x1, y2, backU0, backV0, back},
                            {x1, y1, backU0, backV1, back},
                            {x2, y1, backU1, backV1, back}}, 0, 0, 1, light);
                }
                if (tileY == height - 1) {
                    cullforge$quad(pose, consumer, new float[][]{
                            {x2, y2, backU0, backV0, front},
                            {x1, y2, backU1, backV0, front},
                            {x1, y2, backU1, edgeV, back},
                            {x2, y2, backU0, edgeV, back}}, 0, 1, 0, light);
                }
                if (tileY == 0) {
                    cullforge$quad(pose, consumer, new float[][]{
                            {x2, y1, backU0, backV0, back},
                            {x1, y1, backU1, backV0, back},
                            {x1, y1, backU1, edgeV, front},
                            {x2, y1, backU0, edgeV, front}}, 0, -1, 0, light);
                }
                if (tileX == width - 1) {
                    cullforge$quad(pose, consumer, new float[][]{
                            {x2, y2, edgeU, backV0, back},
                            {x2, y1, edgeU, backV1, back},
                            {x2, y1, backU0, backV1, front},
                            {x2, y2, backU0, backV0, front}}, -1, 0, 0, light);
                }
                if (tileX == 0) {
                    cullforge$quad(pose, consumer, new float[][]{
                            {x1, y2, edgeU, backV0, front},
                            {x1, y1, edgeU, backV1, front},
                            {x1, y1, backU0, backV1, back},
                            {x1, y2, backU0, backV0, back}}, 1, 0, 0, light);
                }
            }
        }
        ci.cancel();
    }
}
