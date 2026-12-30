package com.arzh.vexor.memoryfix.hash;

import com.arzh.vexor.memoryfix.mixin.accessors.SliceShapeAccess;
import it.unimi.dsi.fastutil.Hash;

import java.util.Objects;

public class SliceShapeHash implements Hash.Strategy<SliceShapeAccess> {
    public static final SliceShapeHash INSTANCE = new SliceShapeHash();

    @Override
    public int hashCode(SliceShapeAccess shape) {
        return Objects.hash(shape.getAxis(),
                DiscreteVSHash.INSTANCE.hashCode(shape.getShape()),
                VoxelShapeHash.INSTANCE.hashCode(shape.getDelegate()));
    }

    @Override
    public boolean equals(SliceShapeAccess a, SliceShapeAccess b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return Objects.equals(a.getAxis(), b.getAxis())
                && VoxelShapeHash.INSTANCE.equals(a.getDelegate(), b.getDelegate())
                && DiscreteVSHash.INSTANCE.equals(a.getShape(), b.getShape());
    }
}
