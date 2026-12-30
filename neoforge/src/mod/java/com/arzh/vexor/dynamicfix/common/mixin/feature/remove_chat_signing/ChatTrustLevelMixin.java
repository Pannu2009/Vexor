package com.arzh.vexor.dynamicfix.common.mixin.feature.remove_chat_signing;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.multiplayer.chat.ChatTrustLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * With chat signing removed there is nothing to distrust, so every message is
 * presented at the secure trust level and no warning indicators appear.
 */
@Mixin(ChatTrustLevel.class)
@ClientOnlyMixin
public class ChatTrustLevelMixin {
    @Inject(method = "evaluate", at = @At("HEAD"), cancellable = true)
    private static void vexor$trustAllChat(CallbackInfoReturnable<ChatTrustLevel> cir) {
        cir.setReturnValue(ChatTrustLevel.SECURE);
    }
}
