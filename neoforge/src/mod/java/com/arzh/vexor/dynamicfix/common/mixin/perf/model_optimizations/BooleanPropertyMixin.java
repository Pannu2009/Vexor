package com.arzh.vexor.dynamicfix.common.mixin.perf.model_optimizations;

import com.google.common.collect.ImmutableSet;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Every boolean property holds the same two values, so comparing the value
 * sets during equals can be answered without doing the work.
 */
@Mixin(BooleanProperty.class)
public class BooleanPropertyMixin {

    @Redirect(method = "equals",
            at = @At(value = "INVOKE",
                    target = "Lcom/google/common/collect/ImmutableSet;equals(Ljava/lang/Object;)Z",
                    remap = false),
            remap = false)
    private boolean dynamicfix$setsAlwaysMatch(ImmutableSet values, Object other) {
        return true;
    }
}
