package com.arzh.vexor.cullforge.mixin.blocks;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.block.LeavesCulling;
import com.arzh.vexor.cullforge.api.block.BlockCulling;
import com.arzh.vexor.cullforge.config.option.LeavesCullingMode;
import com.arzh.vexor.cullforge.utils.CullingUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Optional;

@Mixin(value = LeavesBlock.class, priority = 1220)
public class LeavesBlock_typesMixin extends Block implements BlockCulling, LeavesCulling {

    @Shadow
    @Final
    public static IntegerProperty DISTANCE;

    public LeavesBlock_typesMixin(Properties settings) {
        super(settings);
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighbour, Direction direction) {
        LeavesCullingMode mode = CullForge.CONFIG.leavesCullingMode;
        boolean blanketCull = mode == LeavesCullingMode.FAST
                || CullingUtils.areLeavesOpaque()
                || (mode == LeavesCullingMode.VERTICAL && direction.getAxis() == Direction.Axis.Y);
        if (!blanketCull) {
            return super.skipRendering(state, neighbour, direction);
        }
        return neighbour.getBlock() instanceof LeavesCulling
                || super.skipRendering(state, neighbour, direction);
    }

    @Override
    public boolean cullforge$usesCustomShouldDrawFace(BlockState state) {
        return CullForge.CONFIG.leavesCullingMode != LeavesCullingMode.DEFAULT;
    }

    @Override
    public Optional<Boolean> cullforge$customShouldDrawFace(BlockGetter view, BlockState thisState,
                                                            BlockState sideState, BlockPos thisPos,
                                                            BlockPos sidePos, Direction side) {
        return switch (CullForge.CONFIG.leavesCullingMode) {
            case STATE -> cullforge$stateModeAnswer(sideState);
            case CHECK -> CullingUtils.shouldDrawFaceCheck(view, sideState, thisPos, sidePos, side);
            case GAP -> CullingUtils.shouldDrawFaceGap(view, sideState, sidePos, side);
            case DEPTH -> CullingUtils.shouldDrawFaceDepth(view, sideState, sidePos, side);
            case RANDOM -> CullingUtils.shouldDrawFaceRandom(view, sideState, sidePos, side);
            default -> Optional.empty();
        };
    }

    @Unique
    private static Optional<Boolean> cullforge$stateModeAnswer(BlockState sideState) {
        boolean patternedLeaf = sideState.getBlock() instanceof LeavesBlock
                && sideState.getValue(DISTANCE) % 3 != 1;
        return patternedLeaf ? Optional.of(false) : Optional.empty();
    }

    @Override
    public boolean cullforge$cantCullAgainst(BlockState state, Direction side) {
        return true;
    }
}
