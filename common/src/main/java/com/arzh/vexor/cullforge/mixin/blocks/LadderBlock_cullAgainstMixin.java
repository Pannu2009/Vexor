package com.arzh.vexor.cullforge.mixin.blocks;

import com.arzh.vexor.cullforge.api.block.BlockCulling;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

// Neighbour faces are never culled against this block.
@Mixin(LadderBlock.class)
public class LadderBlock_cullAgainstMixin implements BlockCulling {

    @Override
    public boolean cullforge$cantCullAgainst(BlockState state, Direction side) {
        return true;
    }
}
