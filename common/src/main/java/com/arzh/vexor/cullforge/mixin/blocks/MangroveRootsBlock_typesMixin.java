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
import net.minecraft.world.level.block.MangroveRootsBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(value = MangroveRootsBlock.class, priority = 1220)
public class MangroveRootsBlock_typesMixin extends Block implements BlockCulling, LeavesCulling {

    public MangroveRootsBlock_typesMixin(Properties settings) {
        super(settings);
    }

    @Inject(method = "skipRendering", at = @At("HEAD"), cancellable = true)
    private void cullforge$maybeSkipFace(BlockState thisState, BlockState sideState,
                                         Direction face, CallbackInfoReturnable<Boolean> cir) {
        if (!CullForge.CONFIG.includeMangroveRoots) {
            return;
        }
        boolean blanketCull = CullForge.CONFIG.leavesCullingMode == LeavesCullingMode.FAST
                || CullingUtils.areLeavesOpaque();
        if (blanketCull) {
            cir.setReturnValue(sideState.getBlock() instanceof LeavesCulling
                    || super.skipRendering(thisState, sideState, face));
        }
    }

    @Override
    public boolean cullforge$usesCustomShouldDrawFace(BlockState state) {
        return CullForge.CONFIG.includeMangroveRoots
                && CullForge.CONFIG.leavesCullingMode != LeavesCullingMode.DEFAULT;
    }

    @Override
    public Optional<Boolean> cullforge$customShouldDrawFace(BlockGetter view, BlockState thisState,
                                                            BlockState sideState, BlockPos thisPos,
                                                            BlockPos sidePos, Direction side) {
        // Roots have no DISTANCE property, so STATE mode has no opinion here.
        return switch (CullForge.CONFIG.leavesCullingMode) {
            case CHECK -> CullingUtils.shouldDrawFaceCheck(view, sideState, sidePos, thisPos, side);
            case GAP -> CullingUtils.shouldDrawFaceGap(view, sideState, sidePos, side);
            case DEPTH -> CullingUtils.shouldDrawFaceDepth(view, sideState, sidePos, side);
            case RANDOM -> CullingUtils.shouldDrawFaceRandom(view, sideState, sidePos, side);
            default -> Optional.empty();
        };
    }
}
