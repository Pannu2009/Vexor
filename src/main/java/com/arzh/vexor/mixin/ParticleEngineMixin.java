package com.arzh.vexor.mixin;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.arzh.vexor.feature.skips.SkipLogic;
import com.arzh.vexor.feature.visual.ParticleCapLogic;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skip spawning empty (null) particles: a provable no-op. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    private static boolean vexor$observed;
    private static long vexor$windowStart;
    private static int vexor$countInWindow;
    @Inject(method = "add(Lnet/minecraft/client/particle/Particle;)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$skipEmptyParticle(Particle particle, CallbackInfo ci) {
        // Diagnostics fast path: after the first call this is one plain
        // boolean read — no synchronized set, hash or log on the hot path.
        if (!vexor$observed) {
            vexor$observed = true;
            MixinDiagnosticsLog.mark("ParticleEngineMixin");
        }
        if (particle == null) {
            if (VexorConfig.moduleAllowed("small-skips") && VexorConfig.skipEmptyParticles) ci.cancel();
            return;
        }
        int cap = VexorConfig.particleCapPer50ms;
        if (cap > 0 && VexorConfig.moduleAllowed("particle-cap")) {
            long now = System.nanoTime();
            if (now - vexor$windowStart >= 50_000_000L) { vexor$windowStart = now; vexor$countInWindow = 0; }
            if (!ParticleCapLogic.shouldSpawn(vexor$countInWindow, cap)) { ci.cancel(); return; }
            vexor$countInWindow++;
        }
    }
}
