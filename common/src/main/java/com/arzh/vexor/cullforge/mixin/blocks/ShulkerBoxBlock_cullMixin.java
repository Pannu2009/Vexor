package com.arzh.vexor.cullforge.mixin.blocks;

import com.arzh.vexor.cullforge.api.block.BlockCulling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ShulkerBoxBlock.class)
public class ShulkerBoxBlock_cullMixin extends Block implements BlockCulling {

    public ShulkerBoxBlock_cullMixin(Properties settings) {
        super(settings);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.block();
    }

    @Override
    public boolean cullforge$cantCullAgainst(BlockState state, @Nullable Direction side) {
        // Only the back face (opposite FACING) may cull a neighbour.
        return side != state.getValue(DirectionalBlock.FACING).getOpposite();
    }
}
