package com.arzh.vexor.cullforge.mixin.blockstates;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.block.BlockCulling;
import com.arzh.vexor.cullforge.api.blockstate.StateCulling;
import com.arzh.vexor.cullforge.utils.CullingUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Default culling behaviour carried by every block; specific blocks layer
// their own answers on top through higher-priority mixins.
@Mixin(value = Block.class, priority = 2500)
public class Block_drawSideMixin implements BlockCulling {

    @Unique
    private boolean cullforge$cullingAllowed;

    @Override
    public boolean cullforge$cantCullAgainst(BlockState state, Direction side) {
        return state.is(CullForge.DONT_CULL);
    }

    @Override
    public boolean cullforge$shouldAttemptToCull(BlockState state, Direction side, BlockGetter level, BlockPos pos) {
        return ((StateCulling) state).cullforge$hasQuadsOnSide(side);
    }

    @Override
    public boolean cullforge$shouldAttemptToCullAgainst(BlockState state, Direction side, BlockGetter level, BlockPos pos) {
        return !((StateCulling) state).cullforge$hasTextureTranslucency(side);
    }

    @Override
    public boolean cullforge$canCull() {
        return this.cullforge$cullingAllowed;
    }

    @Override
    public void cullforge$setCanCull(boolean canCull) {
        this.cullforge$cullingAllowed = canCull;
    }

    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private static void cullforge$routeFaceDecision(BlockState state, BlockGetter world, BlockPos pos,
                                                    Direction side, BlockPos otherPos,
                                                    CallbackInfoReturnable<Boolean> cir) {
        boolean active = CullForge.CONFIG.useBlockStateCulling
                && ((StateCulling) state).cullforge$canCull();
        if (active) {
            cir.setReturnValue(CullingUtils.shouldDrawSideCulling(state, world, pos, side, otherPos));
        }
    }
}
