package com.arzh.vexor.swiftdraw.injection.mixins.fast_text_lookup;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Text rendering asks for the same layer consumer and font set over and
 * over, glyph after glyph. Remember the last answer to each question.
 */
@Mixin(Font.StringRenderOutput.class)
public abstract class MixinTextRenderer_Drawer {

    @Unique
    private RenderType swiftdraw$cachedLayer;

    @Unique
    private VertexConsumer swiftdraw$cachedConsumer;

    @Unique
    private ResourceLocation swiftdraw$cachedFontId;

    @Unique
    private FontSet swiftdraw$cachedFontSet;

    @Redirect(method = "accept", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private VertexConsumer swiftdraw$consumerFor(MultiBufferSource buffers, RenderType layer) {
        // A consumer that stopped building was drawn mid-string; the
        // cached reference is stale even if the layer still matches.
        boolean stale = this.swiftdraw$cachedConsumer instanceof BufferBuilder builder && !builder.building;
        if (!stale && this.swiftdraw$cachedLayer == layer) {
            return this.swiftdraw$cachedConsumer;
        }
        this.swiftdraw$cachedLayer = layer;
        this.swiftdraw$cachedConsumer = buffers.getBuffer(layer);
        return this.swiftdraw$cachedConsumer;
    }

    @Redirect(method = "accept", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;getFontSet(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/gui/font/FontSet;"))
    private FontSet swiftdraw$fontSetFor(Font font, ResourceLocation id) {
        if (this.swiftdraw$cachedFontId != id) {
            this.swiftdraw$cachedFontId = id;
            this.swiftdraw$cachedFontSet = font.getFontSet(id);
        }
        return this.swiftdraw$cachedFontSet;
    }
}
