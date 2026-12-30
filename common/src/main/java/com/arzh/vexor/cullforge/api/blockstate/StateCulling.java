package com.arzh.vexor.cullforge.api.blockstate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

public interface StateCulling {
    default boolean cullforge$hasTextureTranslucency(@Nullable Direction direction) {
        return true;
    }

    default void cullforge$setHasTextureTranslucency(boolean value) {
    }

    default boolean cullforge$hasQuadsOnSide(@Nullable Direction direction) {
        return true;
    }

    default void cullforge$setHasQuadsOnSide(byte value) {
    }

    boolean cullforge$usesCustomShouldDrawFace();

    Optional<Boolean> cullforge$customShouldDrawFace(BlockGetter view, BlockState sideState, BlockPos thisPos,
                                                      BlockPos sidePos, Direction side);

    boolean cullforge$shouldAttemptToCull(Direction side, BlockGetter getter, BlockPos pos);

    boolean cullforge$shouldAttemptToCullAgainst(Direction side, BlockGetter level, BlockPos pos);

    boolean cullforge$cantCullAgainst(Direction side);

    default boolean cullforge$canCull() {
        return false;
    }
}
