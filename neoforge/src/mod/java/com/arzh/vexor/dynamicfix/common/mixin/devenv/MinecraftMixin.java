package com.arzh.vexor.dynamicfix.common.mixin.devenv;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.main.GameConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@ClientOnlyMixin
@Mixin(Minecraft.class)
public class MinecraftMixin {
    /**
     * @author Arzh
     * @reason Dev launches have no real session, so use the offline service
     *         directly instead of attempting authentication and logging the
     *         resulting failure.
     */
    @Overwrite
    private UserApiService createUserApiService(
            YggdrasilAuthenticationService authenticationService, GameConfig gameConfig) {
        return UserApiService.OFFLINE;
    }
}
