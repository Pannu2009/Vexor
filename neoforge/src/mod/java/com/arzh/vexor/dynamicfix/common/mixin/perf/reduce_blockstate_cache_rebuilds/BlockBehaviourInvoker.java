package com.arzh.vexor.dynamicfix.common.mixin.perf.reduce_blockstate_cache_rebuilds;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes the protected per-state queries the cache rebuild path needs. */
@Mixin(BlockBehaviour.class)
public interface BlockBehaviourInvoker {
    @Invoker
    FluidState invokeGetFluidState(BlockState blockState);

    @Invoker
    boolean invokeIsRandomlyTicking(BlockState blockState);
}
