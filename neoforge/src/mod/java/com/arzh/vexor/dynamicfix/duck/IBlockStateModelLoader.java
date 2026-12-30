package com.arzh.vexor.dynamicfix.duck;

import net.minecraft.client.resources.model.ModelResourceLocation;

/** On-demand loading hook added to the blockstate model loader. */
public interface IBlockStateModelLoader {
    void loadSpecificBlock(ModelResourceLocation location);
}
