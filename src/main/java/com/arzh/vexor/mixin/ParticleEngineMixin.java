package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.feature.skips.SkipLogic;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skip spawning empty (null) particles: a provable no-op. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Inject(method = "add(Lnet/minecraft/client/particle/Particle;)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$skipEmptyParticle(Particle particle, CallbackInfo ci) {
        if (VexorConfig.moduleAllowed("small-skips") && VexorConfig.skipEmptyParticles
                && SkipLogic.particleIsEmpty(particle)) {
            ci.cancel();
        }
    }
}
