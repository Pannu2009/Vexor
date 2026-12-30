package com.arzh.vexor.cullforge.mixin;

import com.arzh.vexor.cullforge.CullForge;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(LevelRenderer.class)
public class LevelRenderer_rainMixin {

    @Shadow
    private Frustum cullingFrustum;

    @Inject(
            method = "renderSnowAndRain",
            locals = LocalCapture.CAPTURE_FAILSOFT,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getBiome("
                            + "Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;",
                    shift = At.Shift.BEFORE
            )
    )
    private void cullforge$testColumnVisibility(LightTexture lightTexture, float tickDelta,
                                                double cameraX, double cameraY, double cameraZ,
                                                CallbackInfo ci, float rainLevel, Level level,
                                                int minX, int minY, int minZ, Tesselator tesselator,
                                                BufferBuilder bufferBuilder, int x, int z, float scale,
                                                BlockPos.MutableBlockPos pos,
                                                @Share("skipLoop") LocalBooleanRef skipColumn) {
        if (!CullForge.CONFIG.rainCulling) {
            return;
        }
        AABB column = new AABB(
                pos.getX() + 1,
                level.getHeight(),
                pos.getZ() + 1,
                pos.getX(),
                level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()),
                pos.getZ());
        skipColumn.set(!cullingFrustum.isVisible(column));
    }

    @WrapOperation(
            method = "renderSnowAndRain",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Biome;hasPrecipitation()Z"
            )
    )
    private boolean cullforge$precipitationAllowed(Biome biome, Operation<Boolean> original,
                                                   @Share("skipLoop") LocalBooleanRef skipColumn) {
        return !skipColumn.get() && original.call(biome);
    }
}
