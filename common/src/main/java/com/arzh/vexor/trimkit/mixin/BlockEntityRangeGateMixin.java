package com.arzh.vexor.trimkit.mixin;

import com.arzh.vexor.trimkit.TrimSettings;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops block-entity draws past a horizontal range cap; ticking is untouched. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRangeGateMixin {
    @Shadow
    public Camera camera;

    @Shadow
    public abstract <E extends BlockEntity> BlockEntityRenderer<E> getRenderer(E blockEntity);

    @Unique
    private static boolean trimkit$beyondRange(BlockPos pos, Vec3 eye, int capBlocks) {
        double offsetX = pos.getX() + 0.5D - eye.x;
        double offsetZ = pos.getZ() + 0.5D - eye.z;
        double limit = (double) capBlocks * (double) capBlocks;
        return offsetX * offsetX + offsetZ * offsetZ > limit;
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity> void trimkit$gateByRange(E entity, float partialTick,
                                                             PoseStack pose, MultiBufferSource buffers,
                                                             CallbackInfo ci) {
        int cap = TrimSettings.performance().entityRenderDistance;
        if (cap <= 0 || this.camera == null) {
            return;
        }
        BlockEntityRenderer<E> renderer = this.getRenderer(entity);
        boolean exempt = renderer == null || renderer.shouldRenderOffScreen(entity);
        if (!exempt && trimkit$beyondRange(entity.getBlockPos(), this.camera.getPosition(), cap)) {
            ci.cancel();
        }
    }
}
