package com.arzh.vexor.dynamicfix.duck;

import net.minecraft.client.resources.model.BakedModel;

/** A block state that carries its baked model directly. */
public interface IModelHoldingBlockState {
    BakedModel dynamicfix$getModel();

    void dynamicfix$setModel(BakedModel model);
}
