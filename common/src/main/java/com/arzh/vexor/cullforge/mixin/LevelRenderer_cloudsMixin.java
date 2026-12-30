package com.arzh.vexor.cullforge.mixin;

import com.arzh.vexor.cullforge.CullForge;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
public class LevelRenderer_cloudsMixin {

    @Unique
    private static final float cullforge$UV_SCALE = 0.00390625F;
    @Unique
    private static final float cullforge$EPSILON = 9.765625E-4F;
    @Unique
    private static final float cullforge$ALPHA = 0.8F;

    @Shadow
    @Nullable
    private CloudStatus prevCloudsType;

    /** Corners are {x, y, z, uSource, vSource}; UVs are source * scale + offset. */
    @Unique
    private void cullforge$quad(BufferBuilder builder, float[][] corners, float red, float green, float blue,
                                float normalX, float normalY, float normalZ, float uOffset, float vOffset) {
        for (float[] corner : corners) {
            builder.addVertex(corner[0], corner[1], corner[2])
                    .setUv(corner[3] * cullforge$UV_SCALE + uOffset,
                            corner[4] * cullforge$UV_SCALE + vOffset)
                    .setColor(red, green, blue, cullforge$ALPHA)
                    .setNormal(normalX, normalY, normalZ);
        }
    }

    @Inject(method = "buildClouds", at = @At("HEAD"), cancellable = true)
    private void cullforge$buildCulledClouds(Tesselator tesselator, double x, double y, double z, Vec3 color,
                                             CallbackInfoReturnable<MeshData> cir) {
        if (!CullForge.CONFIG.cloudCulling) {
            return;
        }
        float uOffset = (float) Mth.floor(x) * cullforge$UV_SCALE;
        float vOffset = (float) Mth.floor(z) * cullforge$UV_SCALE;
        float red = (float) color.x;
        float green = (float) color.y;
        float blue = (float) color.z;
        float baseY = (float) Math.floor(y / 4.0) * 4.0F;
        BufferBuilder builder = tesselator.begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        if (prevCloudsType == CloudStatus.FANCY) {
            cullforge$fancyCells(builder, baseY, red, green, blue, uOffset, vOffset);
        } else {
            cullforge$flatSheet(builder, baseY, red, green, blue, uOffset, vOffset);
        }
        cir.setReturnValue(builder.buildOrThrow());
    }

    @Unique
    private void cullforge$fancyCells(BufferBuilder builder, float baseY, float red, float green, float blue,
                                      float uOffset, float vOffset) {
        RenderSystem.enableCull();
        float topY = baseY + 4.0F;
        for (int cellX = -3; cellX <= 4; cellX++) {
            for (int cellZ = -3; cellZ <= 4; cellZ++) {
                float ox = (float) (cellX * 8);
                float oz = (float) (cellZ * 8);
                if (baseY > -5.0F) {
                    cullforge$quad(builder, new float[][]{
                            {ox, baseY, oz, ox, oz},
                            {ox + 8.0F, baseY, oz, ox + 8.0F, oz},
                            {ox + 8.0F, baseY, oz + 8.0F, ox + 8.0F, oz + 8.0F},
                            {ox, baseY, oz + 8.0F, ox, oz + 8.0F}},
                            red * 0.7F, green * 0.7F, blue * 0.7F, 0.0F, -1.0F, 0.0F, uOffset, vOffset);
                }
                if (baseY <= 5.0F) {
                    float y = topY - cullforge$EPSILON;
                    cullforge$quad(builder, new float[][]{
                            {ox, y, oz + 8.0F, ox, oz + 8.0F},
                            {ox + 8.0F, y, oz + 8.0F, ox + 8.0F, oz + 8.0F},
                            {ox + 8.0F, y, oz, ox + 8.0F, oz},
                            {ox, y, oz, ox, oz}},
                            red, green, blue, 0.0F, 1.0F, 0.0F, uOffset, vOffset);
                }
                if (cellX > -1) {
                    for (int strip = 0; strip < 8; strip++) {
                        float sx = ox + (float) strip;
                        float u = sx + 0.5F;
                        cullforge$quad(builder, new float[][]{
                                {sx, baseY, oz + 8.0F, u, oz + 8.0F},
                                {sx, topY, oz + 8.0F, u, oz + 8.0F},
                                {sx, topY, oz, u, oz},
                                {sx, baseY, oz, u, oz}},
                                red * 0.9F, green * 0.9F, blue * 0.9F, -1.0F, 0.0F, 0.0F, uOffset, vOffset);
                    }
                }
                if (cellX <= 1) {
                    for (int strip = 0; strip < 8; strip++) {
                        float sx = ox + (float) strip + 1.0F - cullforge$EPSILON;
                        float u = ox + (float) strip + 0.5F;
                        cullforge$quad(builder, new float[][]{
                                {sx, baseY, oz, u, oz},
                                {sx, topY, oz, u, oz},
                                {sx, topY, oz + 8.0F, u, oz + 8.0F},
                                {sx, baseY, oz + 8.0F, u, oz + 8.0F}},
                                red * 0.9F, green * 0.9F, blue * 0.9F, 1.0F, 0.0F, 0.0F, uOffset, vOffset);
                    }
                }
                if (cellZ > -1) {
                    for (int strip = 0; strip < 8; strip++) {
                        float sz = oz + (float) strip;
                        float v = sz + 0.5F;
                        cullforge$quad(builder, new float[][]{
                                {ox, topY, sz, ox, v},
                                {ox + 8.0F, topY, sz, ox + 8.0F, v},
                                {ox + 8.0F, baseY, sz, ox + 8.0F, v},
                                {ox, baseY, sz, ox, v}},
                                red * 0.8F, green * 0.8F, blue * 0.8F, 0.0F, 0.0F, -1.0F, uOffset, vOffset);
                    }
                }
                if (cellZ <= 1) {
                    for (int strip = 0; strip < 8; strip++) {
                        float sz = oz + (float) strip + 1.0F - cullforge$EPSILON;
                        float v = oz + (float) strip + 0.5F;
                        cullforge$quad(builder, new float[][]{
                                {ox, baseY, sz, ox, v},
                                {ox + 8.0F, baseY, sz, ox + 8.0F, v},
                                {ox + 8.0F, topY, sz, ox + 8.0F, v},
                                {ox, topY, sz, ox, v}},
                                red * 0.8F, green * 0.8F, blue * 0.8F, 0.0F, 0.0F, 1.0F, uOffset, vOffset);
                    }
                }
            }
        }
    }

    @Unique
    private void cullforge$flatSheet(BufferBuilder builder, float baseY, float red, float green, float blue,
                                     float uOffset, float vOffset) {
        for (int ox = -32; ox < 32; ox += 32) {
            for (int oz = -32; oz < 32; oz += 32) {
                cullforge$quad(builder, new float[][]{
                        {ox, baseY, oz + 32, ox, oz + 32},
                        {ox + 32, baseY, oz + 32, ox + 32, oz + 32},
                        {ox + 32, baseY, oz, ox + 32, oz},
                        {ox, baseY, oz, ox, oz}},
                        red, green, blue, 0.0F, -1.0F, 0.0F, uOffset, vOffset);
            }
        }
    }
}
