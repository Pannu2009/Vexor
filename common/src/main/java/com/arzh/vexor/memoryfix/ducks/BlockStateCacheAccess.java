package com.arzh.vexor.memoryfix.ducks;

import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public interface BlockStateCacheAccess {
    VoxelShape getCollisionShape();

    void setCollisionShape(VoxelShape newShape);

    @Nullable
    VoxelShape[] getOcclusionShapes();

    void setOcclusionShapes(@Nullable VoxelShape[] newShapes);

    boolean[] getFaceSturdy();

    void setFaceSturdy(boolean[] newFaceSturdyArray);
}
