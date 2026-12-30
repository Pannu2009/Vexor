package com.arzh.vexor.dynamicfix.common.mixin.bugfix.sprite_borders;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@ClientOnlyMixin
@Mixin(Gui.class)
public class GuiMixin {
    private static final int dynamicfix$BAR_PIXEL_WIDTH = 182;

    @Shadow
    @Final
    private Minecraft minecraft;

    // Both bars share one width calculation: map the 0..1 progress onto
    // whole pixels so a full bar stops at the sprite border instead of
    // spilling past it.
    private static int dynamicfix$barWidth(float progress) {
        return Mth.lerpDiscrete(progress, 0, dynamicfix$BAR_PIXEL_WIDTH);
    }

    @ModifyArg(
            method = "renderJumpMeter",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIIIIIII)V"),
            index = 7)
    private int dynamicfix$jumpBarWidth(int vanillaWidth, @Local(ordinal = 0) float jumpProgress) {
        return dynamicfix$barWidth(jumpProgress);
    }

    @ModifyArg(
            method = "renderExperienceBar",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIIIIIII)V"),
            index = 7)
    private int dynamicfix$experienceBarWidth(int vanillaWidth) {
        return dynamicfix$barWidth(this.minecraft.player.experienceProgress);
    }
}
