package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rain/snow visual toggle. Weather, sounds and gameplay are untouched. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    private static boolean vexor$observed;
    // rc6 scheduler: while enabled VEXOR holds the section and cancels
    // the vanilla call, re-issuing it to vanilla within the render-frame
    // budget (see VexorRenderer never-lose-dirty contract). Any error
    // fails open: the vanilla call proceeds untouched.
    @Inject(method = "setSectionDirty(III)V", at = @At("HEAD"), cancellable = true)
    private void vexor$sectionDirty(int x, int y, int z, CallbackInfo ci) {
        try {
            if (com.arzh.vexor.feature.renderer.VexorRenderer.onSectionDirty(
                    (LevelRenderer) (Object) this, x, y, z)) ci.cancel();
        } catch (RuntimeException | LinkageError ignored) { }
    }
    @Inject(method = "setBlockDirty(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V", at = @At("HEAD"))
    private void vexor$blockDirty(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        try { if (pos != null) com.arzh.vexor.feature.renderer.VexorRenderer.onBlockDirty(pos.getX(), pos.getY(), pos.getZ()); }
        catch (RuntimeException | LinkageError ignored) { }
    }
    @Inject(method = "allChanged()V", at = @At("HEAD"))
    private void vexor$allChanged(CallbackInfo ci) {
        try { com.arzh.vexor.feature.renderer.VexorRenderer.onAllChanged((LevelRenderer) (Object) this); }
        catch (RuntimeException | LinkageError ignored) { }
    }
    @Inject(method = "renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$hideRainAndSnow(LightTexture lightTexture, float partialTick,
                                       double camX, double camY, double camZ, CallbackInfo ci) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("LevelRendererMixin");
        }
        if (VexorConfig.moduleAllowed("popups-weather") && !VexorConfig.showRainAndSnow) {
            ci.cancel();
        }
    }
}
