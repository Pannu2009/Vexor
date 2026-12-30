package com.arzh.vexor.quickcraft.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.arzh.vexor.quickcraft.StackGuard;
import net.minecraft.world.item.ItemStack;

@Mixin(value = ItemStack.class, remap = false)
public class ItemStackGuardMixin implements StackGuard {

    @Unique
    private boolean quickcraft$guarded;

    @Override
    public void quickcraft$setGuarded(boolean guarded) {
        this.quickcraft$guarded = guarded;
    }

    @Inject(method = "setCount", at = @At("HEAD"), cancellable = true, require = 1)
    private void quickcraft$blockCountChangeWhileGuarded(int count, CallbackInfo ci) {
        if (quickcraft$guarded) {
            throw new RuntimeException("A mod has modified a stack during recipe matching!");
        }
    }
}
