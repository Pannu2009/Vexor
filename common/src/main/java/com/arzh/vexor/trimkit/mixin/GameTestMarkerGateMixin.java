package com.arzh.vexor.trimkit.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.debug.GameTestDebugRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Nothing to mark means the game-test debug pass can be skipped entirely. */
@Mixin(GameTestDebugRenderer.class)
public abstract class GameTestMarkerGateMixin {
    @Shadow
    private Map<BlockPos, ?> markers;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void trimkit$skipWhenNoMarkers(PoseStack pose, MultiBufferSource buffers,
                                           double camX, double camY, double camZ, CallbackInfo ci) {
        if (this.markers.isEmpty()) {
            ci.cancel();
        }
    }
}
