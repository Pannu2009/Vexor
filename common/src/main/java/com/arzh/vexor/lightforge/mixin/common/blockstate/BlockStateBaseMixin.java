package com.arzh.vexor.lightforge.mixin.common.blockstate;

import com.arzh.vexor.lightforge.common.blockstate.ExtendedAbstractBlockState;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin extends StateHolder<Block, BlockState>
        implements ExtendedAbstractBlockState {

    protected BlockStateBaseMixin(Block owner, Reference2ObjectArrayMap<Property<?>, Comparable<?>> values,
                                  MapCodec<BlockState> codec) {
        super(owner, values, codec);
    }

    @Shadow
    @Final
    private boolean useShapeForLightOcclusion;

    @Shadow
    @Final
    private boolean canOcclude;

    @Shadow
    public abstract Block getBlock();

    @Unique
    private int lightforge$opacityIfCached = -1;

    @Unique
    private boolean lightforge$conditionallyFullOpaque;

    @Unique
    private boolean lightforge$dynamicLightEmission;

    @Inject(method = "initCache", at = @At("RETURN"))
    public void initLightAccessState(CallbackInfo ci) {
        this.lightforge$conditionallyFullOpaque = this.canOcclude && this.useShapeForLightOcclusion;
        BlockState self = (BlockState) (Object) this;
        if (this.lightforge$conditionallyFullOpaque) {
            this.lightforge$opacityIfCached = -1;
        } else {
            try {
                this.lightforge$opacityIfCached =
                        self.getLightBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            } catch (Exception ex) {
                this.lightforge$opacityIfCached = -1;
            }
        }
        try {
            this.lightforge$dynamicLightEmission =
                    self.getLightEmission() != this.getBlock().defaultBlockState().getLightEmission();
        } catch (Exception ex) {
            this.lightforge$dynamicLightEmission = true;
        }
    }

    @Override
    public final boolean isConditionallyFullOpaque() {
        return this.lightforge$conditionallyFullOpaque;
    }

    @Override
    public final int getOpacityIfCached() {
        return this.lightforge$opacityIfCached;
    }

    @Override
    public boolean lightforge$actuallyDynamicLightEmission() {
        return this.lightforge$dynamicLightEmission;
    }
}
