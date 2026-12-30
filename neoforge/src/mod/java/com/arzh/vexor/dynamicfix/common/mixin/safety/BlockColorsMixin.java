package com.arzh.vexor.dynamicfix.common.mixin.safety;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.color.block.BlockColors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/** Serialise block-colour registration so concurrent registrants cannot corrupt the maps. */
@Mixin(value = BlockColors.class, priority = 700)
@ClientOnlyMixin
public class BlockColorsMixin {
    @Unique
    private final Lock dynamicfix$registrationLock = new ReentrantLock();

    @Inject(method = "register", at = @At("HEAD"))
    private void dynamicfix$lockRegistration(CallbackInfo callback) {
        dynamicfix$registrationLock.lock();
    }

    @Inject(method = "register", at = @At("TAIL"))
    private void dynamicfix$unlockRegistration(CallbackInfo callback) {
        dynamicfix$registrationLock.unlock();
    }
}
