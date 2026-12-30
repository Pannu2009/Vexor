package com.arzh.vexor.cullforge.mixin.blocks;

import com.arzh.vexor.cullforge.api.block.BlockCulling;
import com.arzh.vexor.cullforge.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FletchingTableBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Optional;

// Developer probe: in a dev environment this block never draws a face, so
// placing it against other blocks shows whether they cull correctly.
@Mixin(FletchingTableBlock.class)
public class FletchingTableBlock_devMixin implements BlockCulling {

    @Override
    public boolean cullforge$usesCustomShouldDrawFace(BlockState state) {
        return Services.PLATFORM.isDevelopmentEnvironment();
    }

    @Override
    public Optional<Boolean> cullforge$customShouldDrawFace(BlockGetter view, BlockState thisState,
                                                            BlockState sideState, BlockPos thisPos,
                                                            BlockPos sidePos, Direction side) {
        return Optional.of(false);
    }
}
