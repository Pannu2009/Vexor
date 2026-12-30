package com.arzh.vexor.leakseal.mixin;

import com.arzh.vexor.leakseal.LevelWatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.neoforge.common.NeoForge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Announces every client level swap to {@link LevelWatch} watchers once the
 * render engines have taken the new level, so they can release the old one.
 */
@Mixin(Minecraft.class)
public class LevelEngineMixin {

    @Inject(method = "updateLevelInEngines", at = @At("TAIL"))
    private void announceLevelSwap(ClientLevel level, CallbackInfo ci) {
        NeoForge.EVENT_BUS.post(new LevelWatch.LevelChanged(level));
    }
}
