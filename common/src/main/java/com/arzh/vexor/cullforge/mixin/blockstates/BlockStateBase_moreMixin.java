package com.arzh.vexor.cullforge.mixin.blockstates;

import com.arzh.vexor.cullforge.api.block.BlockCulling;
import com.arzh.vexor.cullforge.api.blockstate.StateCulling;
import com.arzh.vexor.cullforge.utils.BitUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Optional;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBase_moreMixin implements StateCulling {

    // Bit per direction ordinal marking faces with no quads at all.
    @Unique
    private byte cullforge$quadlessFaces;

    @Unique
    private boolean cullforge$textureTranslucent = true;

    @Shadow
    public abstract Block getBlock();

    @Shadow
    protected abstract BlockState asState();

    @Unique
    private BlockCulling cullforge$blockApi() {
        return (BlockCulling) this.getBlock();
    }

    @Override
    public boolean cullforge$hasQuadsOnSide(@Nullable Direction direction) {
        if (direction == null) {
            return this.cullforge$quadlessFaces != BitUtils.ALL_DIRECTIONS;
        }
        return !BitUtils.get(this.cullforge$quadlessFaces, direction.ordinal());
    }

    @Override
    public void cullforge$setHasQuadsOnSide(byte emptyFaceBits) {
        this.cullforge$quadlessFaces = emptyFaceBits;
    }

    @Override
    public boolean cullforge$hasTextureTranslucency(@Nullable Direction direction) {
        return this.cullforge$textureTranslucent;
    }

    @Override
    public void cullforge$setHasTextureTranslucency(boolean value) {
        this.cullforge$textureTranslucent = value;
    }

    @Override
    public final boolean cullforge$usesCustomShouldDrawFace() {
        return this.cullforge$blockApi().cullforge$usesCustomShouldDrawFace(this.asState());
    }

    @Override
    public final Optional<Boolean> cullforge$customShouldDrawFace(BlockGetter view, BlockState sideState,
                                                                  BlockPos thisPos, BlockPos sidePos,
                                                                  Direction side) {
        return this.cullforge$blockApi().cullforge$customShouldDrawFace(
                view, this.asState(), sideState, thisPos, sidePos, side);
    }

    @Override
    public boolean cullforge$shouldAttemptToCull(Direction side, BlockGetter level, BlockPos pos) {
        return this.cullforge$blockApi().cullforge$shouldAttemptToCull(this.asState(), side, level, pos);
    }

    @Override
    public boolean cullforge$shouldAttemptToCullAgainst(Direction side, BlockGetter level, BlockPos pos) {
        return this.cullforge$blockApi().cullforge$shouldAttemptToCullAgainst(this.asState(), side, level, pos);
    }

    @Override
    public final boolean cullforge$cantCullAgainst(Direction side) {
        return this.cullforge$blockApi().cullforge$cantCullAgainst(this.asState(), side);
    }

    @Override
    public final boolean cullforge$canCull() {
        return this.cullforge$blockApi().cullforge$canCull();
    }
}
