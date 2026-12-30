package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.duck.IModelHoldingBlockState;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.lang.ref.SoftReference;

/** Lets each block state remember its baked model through a soft reference. */
@Mixin(BlockBehaviour.BlockStateBase.class)
@ClientOnlyMixin
public class BlockStateBaseMixin implements IModelHoldingBlockState {

    @Unique
    private volatile SoftReference<BakedModel> dynamicfix$cachedModel;

    @Override
    public BakedModel dynamicfix$getModel() {
        SoftReference<BakedModel> held = this.dynamicfix$cachedModel;
        return held == null ? null : held.get();
    }

    @Override
    public void dynamicfix$setModel(BakedModel model) {
        this.dynamicfix$cachedModel = model == null ? null : new SoftReference<>(model);
    }
}
