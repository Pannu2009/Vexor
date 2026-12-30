package com.arzh.vexor.memoryfix.hash;

import com.arzh.vexor.memoryfix.mixin.accessors.ArrayVSAccess;
import it.unimi.dsi.fastutil.Hash;

import java.util.Objects;

public class ArrayVoxelShapeHash implements Hash.Strategy<ArrayVSAccess> {
    public static final ArrayVoxelShapeHash INSTANCE = new ArrayVoxelShapeHash();

    @Override
    public int hashCode(ArrayVSAccess shape) {
        return Objects.hash(shape.getXPoints(), shape.getYPoints(), shape.getZPoints(),
                DiscreteVSHash.INSTANCE.hashCode(shape.getShape()));
    }

    @Override
    public boolean equals(ArrayVSAccess a, ArrayVSAccess b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return Objects.equals(a.getXPoints(), b.getXPoints())
                && Objects.equals(a.getYPoints(), b.getYPoints())
                && Objects.equals(a.getZPoints(), b.getZPoints())
                && DiscreteVSHash.INSTANCE.equals(a.getShape(), b.getShape());
    }
}
