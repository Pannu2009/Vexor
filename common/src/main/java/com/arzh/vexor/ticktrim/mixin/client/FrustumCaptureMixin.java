package com.arzh.vexor.ticktrim.mixin.client;

import com.arzh.vexor.ticktrim.TickGate;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class FrustumCaptureMixin {

    @Shadow
    private Frustum cullingFrustum;

    @Inject(method = "prepareCullFrustum(Lnet/minecraft/world/phys/Vec3;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V",
            at = @At("RETURN"))
    private void vexor$captureFrustum(Vec3 cameraPos, Matrix4f frustumMatrix, Matrix4f projectionMatrix,
                                      CallbackInfo ci) {
        TickGate.INSTANCE.installViewTest(box -> cullingFrustum.isVisible(box.inflate(1.0)));
    }
}
