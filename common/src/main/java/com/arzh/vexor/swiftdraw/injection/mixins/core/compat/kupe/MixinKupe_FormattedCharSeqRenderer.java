package com.arzh.vexor.swiftdraw.injection.mixins.core.compat.kupe;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

@SuppressWarnings("UnresolvedMixinReference")
@Mixin(targets = "cc.cosmetica.kupe.impl.text.FormattedCharSeqRenderer", remap = false)
@Pseudo
public abstract class MixinKupe_FormattedCharSeqRenderer {

    @Unique
    private static final Field swiftdraw$graphicsField = swiftdraw$findGraphicsField();

    @Unique
    private Object swiftdraw$canvas;

    @Unique
    private static Field swiftdraw$findGraphicsField() {
        try {
            Field field = Class.forName("cc.cosmetica.kupe.impl.PoseCanvas").getDeclaredField("graphics");
            field.setAccessible(true);
            return field;
        } catch (Throwable t) {
            throw new RuntimeException("SwiftDraw could not set up Kupe compatibility. Try updating Kupe and vexor before reporting this on GitHub", t);
        }
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void swiftdraw$rememberCanvas(@Coerce Object canvas, int x, int y, int colour, CallbackInfo ci) {
        this.swiftdraw$canvas = canvas;
    }

    // Kupe renders through its own GuiGraphics; use that buffer source,
    // not the global one, so its text joins the right batch.
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private MultiBufferSource.BufferSource swiftdraw$canvasBuffers(RenderBuffers buffers) {
        try {
            return ((GuiGraphics) swiftdraw$graphicsField.get(this.swiftdraw$canvas)).bufferSource;
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }
}
