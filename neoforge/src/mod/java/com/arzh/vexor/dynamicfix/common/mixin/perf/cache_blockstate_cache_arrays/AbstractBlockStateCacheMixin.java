package com.arzh.vexor.dynamicfix.common.mixin.perf.cache_blockstate_cache_arrays;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Enum {@code values()} clones its array on every call, and a block-state
 * cache is built per state. Handing out one shared copy of each enum's values
 * removes that repeated allocation during startup.
 */
@Mixin(BlockBehaviour.BlockStateBase.Cache.class)
public class AbstractBlockStateCacheMixin {

    @Unique
    private static final SupportType[] VEXOR$SUPPORT_TYPES = SupportType.values();

    @Unique
    private static final Direction.Axis[] VEXOR$AXES = Direction.Axis.values();

    @Redirect(method = "<init>(Lnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/SupportType;values()[Lnet/minecraft/world/level/block/SupportType;"))
    private SupportType[] vexor$sharedSupportTypes() {
        return VEXOR$SUPPORT_TYPES;
    }

    @Redirect(method = "<init>(Lnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/core/Direction$Axis;values()[Lnet/minecraft/core/Direction$Axis;"))
    private Direction.Axis[] vexor$sharedAxes() {
        return VEXOR$AXES;
    }
}
