package com.arzh.vexor.dynamicfix.common.mixin.feature.remove_chat_signing;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.mojang.authlib.minecraft.UserApiService;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.nio.file.Path;

/**
 * Never fetches or stores a profile key pair: the empty manager is always
 * handed out, so no chat-signing keys are requested from the account service.
 */
@Mixin(ProfileKeyPairManager.class)
@ClientOnlyMixin
public interface ProfileKeyPairManagerMixin {
    /**
     * @author Vexor
     * @reason chat signing is disabled, so no key pair is ever needed
     */
    @Overwrite
    static ProfileKeyPairManager create(UserApiService userApiService, User user, Path gameDirectory) {
        return ProfileKeyPairManager.EMPTY_KEY_MANAGER;
    }
}
