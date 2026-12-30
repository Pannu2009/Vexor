package com.arzh.vexor.dynamicfix.common.mixin.safety;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.color.item.ItemColors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.locks.ReentrantLock;

/**
 * Colour registration can arrive from several threads at once; serialising
 * the whole register call keeps the underlying map consistent.
 */
@Mixin(value = ItemColors.class, priority = 700)
@ClientOnlyMixin
public class ItemColorsMixin {
    @Unique
    private final ReentrantLock dynamicfix$registrationLock = new ReentrantLock();

    @Inject(method = "register", at = @At("HEAD"))
    private void dynamicfix$lockForRegister(CallbackInfo ci) {
        dynamicfix$registrationLock.lock();
    }

    @Inject(method = "register", at = @At("TAIL"))
    private void dynamicfix$unlockAfterRegister(CallbackInfo ci) {
        dynamicfix$registrationLock.unlock();
    }
}
