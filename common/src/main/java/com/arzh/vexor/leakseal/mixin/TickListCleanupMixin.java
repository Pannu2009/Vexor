package com.arzh.vexor.leakseal.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTickList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * After the tick list swaps its passive map into the iterated slot, the
 * passive map is cleared so entities removed during iteration are not kept
 * referenced by the stale copy.
 */
@Mixin(EntityTickList.class)
public class TickListCleanupMixin {

    @Shadow
    private Int2ObjectMap<Entity> passive;

    @Inject(method = "forEach",
            at = @At(value = "FIELD",
                    target = "Lnet/minecraft/world/level/entity/EntityTickList;iterated:Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;",
                    shift = At.Shift.AFTER,
                    ordinal = 2))
    private void clearPassiveAfterSwap(Consumer<Entity> action, CallbackInfo ci) {
        this.passive.clear();
    }
}
