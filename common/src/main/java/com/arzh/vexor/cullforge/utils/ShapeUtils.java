package com.arzh.vexor.cullforge.utils;

import com.mojang.math.OctahedralGroup;
import com.mojang.math.SymmetricGroup3;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4fc;
import org.joml.Vector3i;

import java.util.HashMap;
import java.util.Map;

public class ShapeUtils {
    public static final Map<Matrix4fc, OctahedralGroup> MATRIX_TO_OCTAHEDRAL = buildMatrixTable();

    private static final Vec3 CENTER = new Vec3(0.5, 0.5, 0.5);
    private static final Direction.Axis[] AXES = {Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z};

    private static Map<Matrix4fc, OctahedralGroup> buildMatrixTable() {
        Map<Matrix4fc, OctahedralGroup> table = new HashMap<>();
        for (BlockModelRotation rotation : BlockModelRotation.values()) {
            if (rotation != BlockModelRotation.X0_Y0) {
                table.put(rotation.getRotation().getMatrix(), rotation.actualRotation());
            }
        }
        return table;
    }

    public static VoxelShape rotate(VoxelShape shape, OctahedralGroup octohedralGroup) {
        return rotate(shape, octohedralGroup, CENTER);
    }

    public static VoxelShape rotate(VoxelShape shape, OctahedralGroup octohedralGroup, Vec3 pos) {
        if (octohedralGroup == OctahedralGroup.IDENTITY) {
            return shape;
        }
        DiscreteVoxelShape rotatedGrid = rotateDiscrete(shape.shape, octohedralGroup);
        if (shape instanceof CubeVoxelShape && CENTER.equals(pos)) {
            return new CubeVoxelShape(rotatedGrid);
        }
        DoubleList[] coords = new DoubleList[3];
        for (int axis = 0; axis < 3; axis++) {
            Direction.Axis sourceAxis = permuteAxis(octohedralGroup.permutation, AXES[axis]);
            coords[axis] = flipAxisIfNeeded(shape.getCoords(sourceAxis),
                    octohedralGroup.inverts(AXES[axis]), pos.get(sourceAxis), pos.get(AXES[axis]));
        }
        return new ArrayVoxelShape(rotatedGrid, coords[0], coords[1], coords[2]);
    }

    static DoubleList flipAxisIfNeeded(DoubleList coords, boolean invert, double from, double to) {
        if (!invert && from == to) {
            return coords;
        }
        DoubleList result = new DoubleArrayList(coords.size());
        if (invert) {
            for (int i = coords.size() - 1; i >= 0; i--) {
                result.add(to - (coords.getDouble(i) - from));
            }
        } else {
            for (int i = 0; i < coords.size(); i++) {
                result.add(coords.getDouble(i) - from + to);
            }
        }
        return result;
    }

    public static Direction.Axis permuteAxis(SymmetricGroup3 symmetricGroup3, Direction.Axis axis) {
        return Direction.Axis.VALUES[symmetricGroup3.permutation(axis.ordinal())];
    }

    public static DiscreteVoxelShape rotateDiscrete(DiscreteVoxelShape discrete, OctahedralGroup octahedralGroup) {
        if (octahedralGroup == OctahedralGroup.IDENTITY) {
            return discrete;
        }
        Vector3i size = rotateOctahedral(octahedralGroup,
                new Vector3i(discrete.getXSize(), discrete.getYSize(), discrete.getZSize()));
        int[] offset = new int[3];
        for (int axis = 0; axis < 3; axis++) {
            int extent = size.get(axis);
            if (extent < 0) {
                size.setComponent(axis, -extent);
                offset[axis] = -extent - 1;
            }
        }
        DiscreteVoxelShape rotated = new BitSetDiscreteVoxelShape(size.x, size.y, size.z);
        Vector3i cell = new Vector3i();
        for (int x = 0; x < discrete.getXSize(); x++) {
            for (int y = 0; y < discrete.getYSize(); y++) {
                for (int z = 0; z < discrete.getZSize(); z++) {
                    if (discrete.isFull(x, y, z)) {
                        rotateOctahedral(octahedralGroup, cell.set(x, y, z));
                        rotated.fill(offset[0] + cell.x, offset[1] + cell.y, offset[2] + cell.z);
                    }
                }
            }
        }
        return rotated;
    }

    public static Vector3i rotateOctahedral(OctahedralGroup permutation, Vector3i vector3i) {
        permuteVector(permutation.permutation, vector3i);
        for (int axis = 0; axis < 3; axis++) {
            if (permutation.inverts(AXES[axis])) {
                vector3i.setComponent(axis, -vector3i.get(axis));
            }
        }
        return vector3i;
    }

    public static Vector3i permuteVector(SymmetricGroup3 group3, Vector3i vector3i) {
        int x = vector3i.get(group3.permutation(0));
        int y = vector3i.get(group3.permutation(1));
        int z = vector3i.get(group3.permutation(2));
        return vector3i.set(x, y, z);
    }

    public static VoxelShape orUnoptimized(VoxelShape first, VoxelShape second) {
        return Shapes.joinUnoptimized(first, second, BooleanOp.OR);
    }
}
