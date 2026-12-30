package com.arzh.vexor.cullforge.api.blockstate;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;

public interface StateCullingShapeCache {
    VoxelShape cullforge$getFaceCullingShape(Direction face);

    void cullforge$initShapeCache();
}
