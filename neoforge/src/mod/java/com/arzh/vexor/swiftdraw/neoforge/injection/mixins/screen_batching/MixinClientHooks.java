package com.arzh.vexor.swiftdraw.neoforge.injection.mixins.screen_batching;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.feature.batching.BatchingBuffers;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientHooks.class)
public abstract class MixinClientHooks {

    // Screen batching is experimental and chat-only for now.
    @WrapOperation(method = {"drawScreen", "lambda$drawScreen$1"}, at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/client/ClientHooks;drawScreenInternal(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private static void swiftdraw$batchChatScreen(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, float partialTick, Operation<Void> original) {
        boolean batch = SwiftDraw.runtimeConfig.experimental_screen_batching
            && screen instanceof ChatScreen;
        if (!batch) {
            original.call(screen, graphics, mouseX, mouseY, partialTick);
            return;
        }
        BatchingBuffers.runBatched(graphics,
            () -> original.call(screen, graphics, mouseX, mouseY, partialTick));
    }
}
