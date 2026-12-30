package com.arzh.vexor.memoryfix.hash;

import com.arzh.vexor.memoryfix.mixin.accessors.BitSetDVSAccess;
import com.arzh.vexor.memoryfix.mixin.accessors.DiscreteVSAccess;
import com.arzh.vexor.memoryfix.mixin.accessors.SubShapeAccess;
import it.unimi.dsi.fastutil.Hash;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;

import java.util.Objects;

public class DiscreteVSHash implements Hash.Strategy<DiscreteVoxelShape> {
    public static final DiscreteVSHash INSTANCE = new DiscreteVSHash();

    @Override
    public int hashCode(DiscreteVoxelShape shape) {
        return hashCode((DiscreteVSAccess) shape);
    }

    public int hashCode(DiscreteVSAccess shape) {
        int result = Objects.hash(shape.getXSize(), shape.getYSize(), shape.getZSize());
        if (shape instanceof SubShapeAccess sub) {
            result = 31 * result + Objects.hash(sub.getStartX(), sub.getStartY(), sub.getStartZ(),
                    sub.getEndX(), sub.getEndY(), sub.getEndZ());
            result = 31 * result + hashCode((DiscreteVSAccess) sub.getParent());
        } else if (shape instanceof BitSetDVSAccess bitSet) {
            result = 31 * result + Objects.hash(bitSet.getXMin(), bitSet.getYMin(), bitSet.getZMin(),
                    bitSet.getXMax(), bitSet.getYMax(), bitSet.getZMax());
            result = 31 * result + Objects.hashCode(bitSet.getStorage());
        } else {
            result = 31 * result + System.identityHashCode(shape);
        }
        return result;
    }

    @Override
    public boolean equals(DiscreteVoxelShape a, DiscreteVoxelShape b) {
        return equals((DiscreteVSAccess) a, (DiscreteVSAccess) b);
    }

    public boolean equals(DiscreteVSAccess a, DiscreteVSAccess b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null || a.getClass() != b.getClass()) {
            return false;
        }
        if (a.getXSize() != b.getXSize() || a.getYSize() != b.getYSize() || a.getZSize() != b.getZSize()) {
            return false;
        }
        if (a instanceof SubShapeAccess subA && b instanceof SubShapeAccess subB) {
            return subA.getStartX() == subB.getStartX() && subA.getStartY() == subB.getStartY()
                    && subA.getStartZ() == subB.getStartZ() && subA.getEndX() == subB.getEndX()
                    && subA.getEndY() == subB.getEndY() && subA.getEndZ() == subB.getEndZ()
                    && equals((DiscreteVSAccess) subA.getParent(), (DiscreteVSAccess) subB.getParent());
        }
        if (a instanceof BitSetDVSAccess bitA && b instanceof BitSetDVSAccess bitB) {
            return bitA.getXMin() == bitB.getXMin() && bitA.getYMin() == bitB.getYMin()
                    && bitA.getZMin() == bitB.getZMin() && bitA.getXMax() == bitB.getXMax()
                    && bitA.getYMax() == bitB.getYMax() && bitA.getZMax() == bitB.getZMax()
                    && bitA.getStorage().equals(bitB.getStorage());
        }
        return a.equals(b);
    }
}
