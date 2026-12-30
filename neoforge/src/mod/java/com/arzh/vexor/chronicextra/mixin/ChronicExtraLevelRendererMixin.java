package com.arzh.vexor.chronicextra.mixin;

import com.arzh.vexor.chronicx.host.ChronicXHost;
import com.arzh.vexor.chronicx.host.core.TerrainLayer;
import com.arzh.vexor.chronicx.host.draw.ChronicXDrawBridge;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ChronicX plug-in: per-frame tick, terrain layer suppression with vanilla
 * fallback, and duplicate-vanilla elimination. While suppression is engaged
 * and a section is ChronicX-READY/EMPTY, its vanilla dirty mark is cancelled
 * so vanilla never rebuilds geometry ChronicX already draws; the host
 * re-dirties those sections on the first fallback frame. Own code.
 */
@Mixin(LevelRenderer.class)
public abstract class ChronicExtraLevelRendererMixin {

    @Inject(method = "setupRender(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;ZZ)V", at = @At("RETURN"))
    private void vexor$chronicxFrame(Camera camera, Frustum frustum,
                                     boolean hasForcedFrustum, boolean spectator,
                                     CallbackInfo ci) {
        ChronicXHost.onRenderFrame();
    }

    @Inject(method = "renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V", at = @At("HEAD"), cancellable = true)
    private void vexor$chronicxLayer(RenderType renderLayer, double x, double y, double z,
                                     Matrix4f modelMatrix, Matrix4f projectionMatrix,
                                     CallbackInfo ci) {
        ChronicXHost.captureFrameMatrices(projectionMatrix, modelMatrix, x, y, z);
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

    /**
     * Whole vanilla compile pass skip, only at full visible coverage while
     * suppressing (every visible section READY/EMPTY). Dirty flags are not
     * cleared by cancelling here, so vanilla compiles everything it missed
     * as soon as suppression ends. require=0: if this target is absent in
     * the running mappings the hook is a no-op and the per-section dirty
     * skip below still applies; vanilla rebuilds as before.
     */
    @Inject(method = "compileSections(Lnet/minecraft/client/Camera;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void vexor$chronicxCompileSections(Camera camera, CallbackInfo ci) {
        if (ChronicXHost.shouldSkipVanillaCompileAll()) {
            ci.cancel();
        }
    }

    @Inject(method = "setBlocksDirty(IIIIII)V", at = @At("HEAD"))
    private void vexor$dirtyArea(int minX, int minY, int minZ,
                                 int maxX, int maxY, int maxZ, CallbackInfo ci) {
        ChronicXHost.invalidateBlock(new net.minecraft.core.BlockPos(minX, minY, minZ));
        ChronicXHost.invalidateBlock(new net.minecraft.core.BlockPos(maxX, maxY, maxZ));
    }

    @Inject(method = "setSectionDirtyWithNeighbors(III)V", at = @At("HEAD"), cancellable = true)
    private void vexor$dirtyNeighbors(int x, int y, int z, CallbackInfo ci) {
        // Decide before invalidation moves READY sections to STALE.
        // Cancel only when the centre and all six neighbours are
        // skip-eligible; otherwise vanilla must dirty the rest.
        boolean skip = ChronicXHost.shouldSkipVanillaRebuild(x, y, z)
                && ChronicXHost.shouldSkipVanillaRebuild(x + 1, y, z)
                && ChronicXHost.shouldSkipVanillaRebuild(x - 1, y, z)
                && ChronicXHost.shouldSkipVanillaRebuild(x, y + 1, z)
                && ChronicXHost.shouldSkipVanillaRebuild(x, y - 1, z)
                && ChronicXHost.shouldSkipVanillaRebuild(x, y, z + 1)
                && ChronicXHost.shouldSkipVanillaRebuild(x, y, z - 1);
        ChronicXHost.invalidateSection(x, y, z);
        ChronicXHost.invalidateSection(x + 1, y, z);
        ChronicXHost.invalidateSection(x - 1, y, z);
        ChronicXHost.invalidateSection(x, y + 1, z);
        ChronicXHost.invalidateSection(x, y - 1, z);
        ChronicXHost.invalidateSection(x, y, z + 1);
        ChronicXHost.invalidateSection(x, y, z - 1);
        if (skip) {
            ChronicXHost.noteSkippedVanillaRebuild(x, y, z);
            ChronicXHost.noteSkippedVanillaRebuild(x + 1, y, z);
            ChronicXHost.noteSkippedVanillaRebuild(x - 1, y, z);
            ChronicXHost.noteSkippedVanillaRebuild(x, y + 1, z);
            ChronicXHost.noteSkippedVanillaRebuild(x, y - 1, z);
            ChronicXHost.noteSkippedVanillaRebuild(x, y, z + 1);
            ChronicXHost.noteSkippedVanillaRebuild(x, y, z - 1);
            ci.cancel();
        }
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"), cancellable = true)
    private void vexor$dirtySection(int x, int y, int z, boolean important, CallbackInfo ci) {
        boolean skip = ChronicXHost.shouldSkipVanillaRebuild(x, y, z);
        ChronicXHost.invalidateSection(x, y, z);
        if (skip) {
            ChronicXHost.noteSkippedVanillaRebuild(x, y, z);
            ci.cancel();
        }
    }

    @Inject(method = "allChanged()V", at = @At("RETURN"))
    private void vexor$allChanged(CallbackInfo ci) {
        ChronicXHost.onAllChanged();
    }
}
