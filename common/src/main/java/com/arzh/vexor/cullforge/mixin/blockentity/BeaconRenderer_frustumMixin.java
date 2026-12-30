package com.arzh.vexor.cullforge.mixin.blockentity;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.mixin.accessors.LevelRendererAccessor;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BeaconRenderer.class)
public class BeaconRenderer_frustumMixin {

    @WrapWithCondition(
            method = "render(Lnet/minecraft/world/level/block/entity/BeaconBlockEntity;"
                    + "FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/BeaconRenderer;"
                            + "renderBeaconBeam(Lcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lnet/minecraft/client/renderer/MultiBufferSource;FJIII)V"
            )
    )
    private boolean cullforge$beamVisible(PoseStack poseStack, MultiBufferSource buffers, float tickDelta,
                                          long worldTime, int yOffset, int maxY, int color,
                                          BeaconBlockEntity beacon) {
        return cullforge$beamInFrustum(beacon.getBlockPos(), yOffset, maxY);
    }

    @Unique
    private boolean cullforge$beamInFrustum(BlockPos pos, int yOffset, int maxY) {
        if (!CullForge.CONFIG.beaconBeamCulling) {
            return true;
        }
        LevelRenderer levelRenderer = Minecraft.getInstance().levelRenderer;
        if (levelRenderer == null) {
            return true;
        }
        int baseY = pos.getY() + yOffset;
        AABB beamBox = new AABB(pos.getX() - 1, baseY - 1, pos.getZ() - 1,
                pos.getX() + 1, Math.min(baseY + maxY, 1024) + 1, pos.getZ() + 1);
        return ((LevelRendererAccessor) levelRenderer).getFrustum().isVisible(beamBox);
    }
}
