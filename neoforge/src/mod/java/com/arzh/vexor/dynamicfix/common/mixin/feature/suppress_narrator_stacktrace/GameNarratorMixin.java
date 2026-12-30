package com.arzh.vexor.dynamicfix.common.mixin.feature.suppress_narrator_stacktrace;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.text2speech.Narrator;
import com.mojang.text2speech.NarratorLinux;
import com.mojang.text2speech.OperatingSystem;
import net.minecraft.client.GameNarrator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** On Linux, build the narrator directly so a missing libflite stays a one-line warning. */
@ClientOnlyMixin
@Mixin(GameNarrator.class)
public class GameNarratorMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/text2speech/Narrator;getNarrator()Lcom/mojang/text2speech/Narrator;"))
    private Narrator dynamicfix$quietNarrator(Operation<Narrator> original) {
        try {
            return OperatingSystem.get() == OperatingSystem.LINUX
                    ? new NarratorLinux() : original.call();
        } catch (Narrator.InitializeException failure) {
            DynamicFix.LOGGER.warn("Failed to initialize Linux Narrator. Make sure you have libflite installed!");
            return Narrator.EMPTY;
        }
    }
}
