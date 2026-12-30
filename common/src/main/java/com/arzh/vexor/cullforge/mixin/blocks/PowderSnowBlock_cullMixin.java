package com.arzh.vexor.cullforge.mixin.blocks;

import com.arzh.vexor.cullforge.api.block.BlockCulling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Optional;

// Powder snow normally culls its own faces against neighbours; answering
// "always draw" here hands that decision back to the generic path.
@Mixin(value = PowderSnowBlock.class, priority = 1200)
public abstract class PowderSnowBlock_cullMixin implements BlockCulling {

    @Override
    public boolean cullforge$usesCustomShouldDrawFace(BlockState state) {
        return true;
    }

    @Override
    public Optional<Boolean> cullforge$customShouldDrawFace(BlockGetter view, BlockState thisState,
                                                            BlockState sideState, BlockPos thisPos,
                                                            BlockPos sidePos, Direction side) {
        return Optional.of(true);
    }
}
