package com.arzh.vexor.dynamicfix.common.mixin.bugfix.ender_dragon_leak;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The dragon model keeps a reference to the last rendered dragon, which in
 * turn keeps its whole client level reachable. Drop it after each render.
 */
@Mixin(EnderDragonRenderer.class)
@ClientOnlyMixin
public abstract class EnderDragonRendererMixin {
    @Shadow
    @Final
    private EnderDragonRenderer.DragonModel model;

    @Inject(
            method = "render(Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN"))
    private void dynamicfix$releaseRenderedDragon(CallbackInfo ci) {
        model.entity = null;
    }
}
