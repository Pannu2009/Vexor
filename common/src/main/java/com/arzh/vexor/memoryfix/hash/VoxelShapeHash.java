package com.arzh.vexor.memoryfix.hash;

import com.arzh.vexor.memoryfix.mixin.accessors.ArrayVSAccess;
import com.arzh.vexor.memoryfix.mixin.accessors.SliceShapeAccess;
import com.arzh.vexor.memoryfix.mixin.accessors.VoxelShapeAccess;
import it.unimi.dsi.fastutil.Hash;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;

public class VoxelShapeHash implements Hash.Strategy<VoxelShape> {
    public static final VoxelShapeHash INSTANCE = new VoxelShapeHash();

    @Override
    public int hashCode(VoxelShape shape) {
        return hashCode((VoxelShapeAccess) shape);
    }

    public int hashCode(VoxelShapeAccess shape) {
        if (shape instanceof SliceShapeAccess slice) {
            return SliceShapeHash.INSTANCE.hashCode(slice);
        }
        if (shape instanceof ArrayVSAccess array) {
            return ArrayVoxelShapeHash.INSTANCE.hashCode(array);
        }
        if ((Object) shape instanceof CubeVoxelShape) {
            return DiscreteVSHash.INSTANCE.hashCode(shape.getShape());
        }
        return System.identityHashCode(shape);
    }

    @Override
    public boolean equals(VoxelShape a, VoxelShape b) {
        return equals((VoxelShapeAccess) a, (VoxelShapeAccess) b);
    }

    public boolean equals(VoxelShapeAccess a, VoxelShapeAccess b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null || a.getClass() != b.getClass()) {
            return false;
        }
        if (a instanceof SliceShapeAccess sliceA && b instanceof SliceShapeAccess sliceB) {
            return SliceShapeHash.INSTANCE.equals(sliceA, sliceB);
        }
        if (a instanceof ArrayVSAccess arrayA && b instanceof ArrayVSAccess arrayB) {
            return ArrayVoxelShapeHash.INSTANCE.equals(arrayA, arrayB);
        }
        if ((Object) a instanceof CubeVoxelShape) {
            return DiscreteVSHash.INSTANCE.equals(a.getShape(), b.getShape());
        }
        return a.equals(b);
    }
}
