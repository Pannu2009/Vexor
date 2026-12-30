package com.arzh.vexor.swiftdraw.injection.mixins.sign_text_buffering;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.feature.core.BufferAllocatorPool;
import com.arzh.vexor.swiftdraw.feature.sign_text_buffering.NoSetTextAnglesMatrixStack;
import com.arzh.vexor.swiftdraw.feature.sign_text_buffering.SignAtlasFramebuffer;
import com.arzh.vexor.swiftdraw.feature.sign_text_buffering.SignTextCache;
import com.arzh.vexor.swiftdraw.injection.interfaces.SignTextAccess;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.SignRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Cacheable sign text is baked once into an atlas framebuffer; after
 * that, drawing a sign is a single textured quad. Baking re-enters the
 * vanilla text renderer with a marker pose stack, which this mixin
 * recognises and lets through untouched.
 */
@Mixin(SignRenderer.class)
public abstract class MixinSignBlockEntityRenderer {

    @Shadow
    @Final
    private Font font;

    @Shadow
    abstract void renderSignText(BlockPos pos, SignText signText, PoseStack pose, MultiBufferSource buffers, int light, int lineHeight, int lineWidth, boolean front);

    @Shadow
    protected abstract void translateSignText(PoseStack pose, boolean front, Vec3 translation);

    @Shadow
    abstract Vec3 getTextOffset();

    @Inject(method = "renderSignText", at = @At("HEAD"), cancellable = true)
    private void swiftdraw$drawBakedText(BlockPos pos, SignText signText, PoseStack pose, MultiBufferSource buffers, int light, int lineHeight, int lineWidth, boolean front, CallbackInfo ci) {
        if (pose instanceof NoSetTextAnglesMatrixStack) {
            return;
        }
        SignTextAccess access = (SignTextAccess) signText;
        if (!access.swiftdraw$shouldCache()) {
            return;
        }
        SignTextCache cache = SwiftDraw.signTextCache;
        SignAtlasFramebuffer.Slot slot = cache.slotCache.getIfPresent(signText);
        if (slot == null) {
            slot = this.swiftdraw$bake(signText, access, cache, light, lineHeight, lineWidth, front);
            if (slot == null) {
                return;
            }
        }
        this.swiftdraw$emitQuad(signText, slot, pose, buffers, light, front);
        ci.cancel();
    }

    /** Bakes the text into a fresh atlas slot; null means "use vanilla". */
    @Unique
    private SignAtlasFramebuffer.Slot swiftdraw$bake(SignText signText, SignTextAccess access,
            SignTextCache cache, int light, int lineHeight, int lineWidth, boolean front) {
        int width = this.swiftdraw$textWidth(signText, lineWidth);
        int height = 4 * lineHeight;
        if (width <= 0 || height <= 0) {
            access.swiftdraw$setShouldCache(false);
            return null;
        }
        int padding = signText.hasGlowingText() ? 2 : 0;
        SignAtlasFramebuffer.Slot slot = cache.signAtlasFramebuffer.findSlot(width + padding, height + padding);
        if (slot == null) {
            SwiftDraw.LOGGER.warn("Failed to find a free slot for sign text ("
                + cache.slotCache.size() + " sign texts in atlas). Falling back to immediate mode rendering.");
            access.swiftdraw$setShouldCache(false);
            return null;
        }

        int atlas = SignAtlasFramebuffer.ATLAS_SIZE;
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(
            new Matrix4f().setOrtho(0F, atlas, atlas, 0F, -1000F, 1000F),
            VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity();
        RenderSystem.applyModelViewMatrix();
        float fogStart = RenderSystem.getShaderFogStart();
        FogRenderer.setupNoFog();
        cache.signAtlasFramebuffer.bindWrite(true);

        ByteBufferBuilder allocator = BufferAllocatorPool.borrowBufferAllocator();
        MultiBufferSource.BufferSource immediate = MultiBufferSource.immediate(allocator);
        PoseStack bakePose = new NoSetTextAnglesMatrixStack();
        bakePose.translate(slot.x, slot.y, 0F);
        bakePose.translate(slot.width / 2F, slot.height / 2F, 0F);
        this.renderSignText(Minecraft.getInstance().cameraEntity.blockPosition(),
            signText, bakePose, immediate, light, lineHeight, lineWidth, front);
        immediate.endBatch();
        BufferAllocatorPool.returnBufferAllocatorSafe(allocator);

        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        RenderSystem.setShaderFogStart(fogStart);
        modelView.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();

        cache.slotCache.put(signText, slot);
        return slot;
    }

    @Unique
    private void swiftdraw$emitQuad(SignText signText, SignAtlasFramebuffer.Slot slot,
            PoseStack pose, MultiBufferSource buffers, int light, boolean front) {
        float atlas = SignAtlasFramebuffer.ATLAS_SIZE;
        float uLeft = slot.x / atlas;
        float uRight = (slot.x + slot.width) / atlas;
        float vTop = 1F - slot.y / atlas;
        float vBottom = 1F - (slot.y + slot.height) / atlas;
        int quadLight = signText.hasGlowingText() ? LightTexture.FULL_BRIGHT : light;

        pose.pushPose();
        this.translateSignText(pose, front, this.getTextOffset());
        pose.translate(-slot.width / 2F, -slot.height / 2F, 0F);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer consumer = buffers.getBuffer(SwiftDraw.signTextCache.renderLayer);
        float[][] corners = {
            {0F, slot.height, uLeft, vBottom},
            {slot.width, slot.height, uRight, vBottom},
            {slot.width, 0F, uRight, vTop},
            {0F, 0F, uLeft, vTop}
        };
        for (float[] corner : corners) {
            consumer.addVertex(matrix, corner[0], corner[1], 0F)
                .setColor(255, 255, 255, 255)
                .setUv(corner[2], corner[3])
                .setLight(quadLight);
        }
        pose.popPose();
    }

    // The bake pass positions text itself; vanilla angle setup would
    // only fight it, so it is skipped for the marker pose stack.
    @Redirect(method = "renderSignText", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/blockentity/SignRenderer;translateSignText(Lcom/mojang/blaze3d/vertex/PoseStack;ZLnet/minecraft/world/phys/Vec3;)V"))
    private void swiftdraw$anglesUnlessBaking(SignRenderer renderer, PoseStack pose, boolean front, Vec3 translation) {
        if (!(pose instanceof NoSetTextAnglesMatrixStack)) {
            this.translateSignText(pose, front, translation);
        }
    }

    /** Widest rendered line, rounded up to even so text is not squished. */
    @Unique
    private int swiftdraw$textWidth(SignText signText, int lineWidth) {
        FormattedCharSequence[] lines = signText.getRenderMessages(
            Minecraft.getInstance().isTextFilteringEnabled(),
            text -> {
                List<FormattedCharSequence> wrapped = this.font.split(text, lineWidth);
                return wrapped.isEmpty() ? FormattedCharSequence.EMPTY : wrapped.get(0);
            });
        int width = 0;
        for (FormattedCharSequence line : lines) {
            width = Math.max(width, this.font.width(line));
        }
        return width % 2 == 0 ? width : width + 1;
    }
}
