package com.arzh.vexor.chronicextra.mixin;

import com.arzh.vexor.chronicx.host.ChronicXHost;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
import com.arzh.vexor.chronicx.host.draw.ChronicXDrawBridge;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ChronicX plug-in: per-frame tick + terrain layer suppression with vanilla fallback. Own code. */
@Mixin(LevelRenderer.class)
public abstract class ChronicExtraLevelRendererMixin {

    @Inject(method = "setupRender", at = @At("RETURN"))
    private void vexor$chronicxFrame(Camera camera, Frustum frustum,
                                     boolean hasForcedFrustum, boolean spectator,
                                     CallbackInfo ci) {
        ChronicXHost.onRenderFrame();
    }

    @Inject(method = "renderSectionLayer", at = @At("HEAD"), cancellable = true)
    private void vexor$chronicxLayer(RenderType renderLayer, double x, double y, double z,
                                     Matrix4f modelMatrix, Matrix4f projectionMatrix,
                                     CallbackInfo ci) {
        ChronicXDrawBridge bridge = ChronicXDrawBridge.instance();
        if (bridge == null) return;
        if (renderLayer == RenderType.solid()) {
            if (bridge.drawPass(TerrainLayer.OPAQUE, projectionMatrix, modelMatrix, x, y, z)) ci.cancel();
        } else if (renderLayer == RenderType.cutoutMipped()) {
            if (bridge.drawPass(TerrainLayer.CUTOUT_MIPPED, projectionMatrix, modelMatrix, x, y, z)) ci.cancel();
        } else if (renderLayer == RenderType.cutout()) {
            // Cutout quads are merged into the cutout-mipped mesh.
            if (bridge.suppressing()) ci.cancel();
        } else if (renderLayer == RenderType.translucent()) {
            if (bridge.drawPass(TerrainLayer.TRANSLUCENT, projectionMatrix, modelMatrix, x, y, z)) ci.cancel();
        } else if (renderLayer == RenderType.tripwire()) {
            if (bridge.suppressing()) ci.cancel();
        }
    }

    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void vexor$dirtyArea(int minX, int minY, int minZ,
                                 int maxX, int maxY, int maxZ, CallbackInfo ci) {
        ChronicXHost.invalidateBlock(new BlockPos(minX, minY, minZ));
        ChronicXHost.invalidateBlock(new BlockPos(maxX, maxY, maxZ));
    }

    @Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"))
    private void vexor$dirtyNeighbors(int x, int y, int z, CallbackInfo ci) {
        ChronicXHost.invalidateSection(x, y, z);
    }

    @Inject(method = "setSectionDirty", at = @At("HEAD"))
    private void vexor$dirtySection(int x, int y, int z, boolean important, CallbackInfo ci) {
        ChronicXHost.invalidateSection(x, y, z);
    }

    @Inject(method = "allChanged", at = @At("RETURN"))
    private void vexor$allChanged(CallbackInfo ci) {
        ChronicXHost.onAllChanged();
    }
}
