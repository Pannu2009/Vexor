package com.arzh.vexor.cullforge.api.model;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

public interface BakedOpacity {
    default void cullforge$resetTranslucencyCache(BlockState state) {
    }

    default @Nullable VoxelShape cullforge$getCullingShape(BlockState state) {
        return null;
    }

    @ApiStatus.Internal
    default void cullforge$setCullingShape(@Nullable VoxelShape cullingShape) {
    }

    @ApiStatus.Internal
    default boolean cullforge$canSetCullingShape() {
        return false;
    }
}
