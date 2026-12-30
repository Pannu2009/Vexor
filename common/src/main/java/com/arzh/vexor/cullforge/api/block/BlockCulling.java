package com.arzh.vexor.cullforge.api.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public interface BlockCulling {
    default boolean cullforge$usesCustomShouldDrawFace(BlockState state) {
        return false;
    }

    default Optional<Boolean> cullforge$customShouldDrawFace(BlockGetter view, BlockState thisState,
                                                              BlockState sideState, BlockPos thisPos,
                                                              BlockPos sidePos, Direction side) {
        return Optional.empty();
    }

    default boolean cullforge$shouldAttemptToCull(BlockState state, @Nullable Direction side,
                                                   BlockGetter level, BlockPos pos) {
        return false;
    }

    default boolean cullforge$shouldAttemptToCullAgainst(BlockState state, @Nullable Direction side,
                                                          BlockGetter level, BlockPos pos) {
        return false;
    }

    default boolean cullforge$cantCullAgainst(BlockState state, @Nullable Direction side) {
        return false;
    }

    default boolean cullforge$canCull() {
        return false;
    }

    default void cullforge$setCanCull(boolean canCull) {
    }
}
