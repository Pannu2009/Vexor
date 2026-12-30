package com.arzh.vexor.cullforge.mixin.blocks;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.block.BlockCulling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.EndGatewayBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(EndGatewayBlock.class)
public abstract class EndGatewayBlock_cullMixin extends BaseEntityBlock implements BlockCulling {

    protected EndGatewayBlock_cullMixin(Properties settings) {
        super(settings);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return CullForge.CONFIG.endGatewayCulling ? RenderShape.MODEL : RenderShape.INVISIBLE;
    }

    @Override
    public boolean cullforge$shouldAttemptToCull(BlockState state, Direction side, BlockGetter level, BlockPos pos) {
        return CullForge.CONFIG.endGatewayCulling;
    }

    @Override
    public boolean cullforge$shouldAttemptToCullAgainst(BlockState state, Direction side, BlockGetter level, BlockPos pos) {
        return CullForge.CONFIG.endGatewayCulling;
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }
}
