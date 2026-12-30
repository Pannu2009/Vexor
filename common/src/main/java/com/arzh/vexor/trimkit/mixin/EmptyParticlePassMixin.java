package com.arzh.vexor.trimkit.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Queue;

/** Skips the particle render pass when every render-type queue is empty. */
@Mixin(ParticleEngine.class)
public abstract class EmptyParticlePassMixin {
    @Shadow
    private Map<ParticleRenderType, Queue<Particle>> particles;

    @Inject(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F)V",
            at = @At("HEAD"), cancellable = true)
    private void trimkit$skipEmptyPass(CallbackInfo ci) {
        boolean anyAlive = this.particles.values().stream().anyMatch(queue -> !queue.isEmpty());
        if (!anyAlive) {
            ci.cancel();
        }
    }
}
