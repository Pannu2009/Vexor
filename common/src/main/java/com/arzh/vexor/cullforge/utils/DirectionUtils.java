package com.arzh.vexor.cullforge.utils;

import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.core.Direction;

import java.util.Arrays;

public class DirectionUtils {
    public static final Direction[] DIRECTIONS = Direction.values();

    private static final Direction[][] EXCLUDING = buildExcludingTable();

    private static Direction[][] buildExcludingTable() {
        Direction[][] table = new Direction[DIRECTIONS.length][];
        for (Direction excluded : DIRECTIONS) {
            table[excluded.ordinal()] = Arrays.stream(DIRECTIONS)
                    .filter(direction -> direction != excluded)
                    .toArray(Direction[]::new);
        }
        return table;
    }

    public static Direction[] getAllDirectionsExcluding(Direction excluding) {
        return EXCLUDING[excluding.ordinal()];
    }

    public static Direction changeDirectionUsingTransformation(Direction dir, ItemTransform transform) {
        float yRotation = transform.rotation.y();
        if (yRotation == 0) {
            return dir.getOpposite();
        }
        if (yRotation == 90) {
            return dir.getCounterClockWise();
        }
        if (yRotation == 270) {
            return dir.getClockWise();
        }
        return dir;
    }

    public static Direction magicalRotation(Direction face, int rotation) {
        switch (rotation) {
            case 90:
                return face.getClockWise(Direction.Axis.Z);
            case 180:
                return face.getAxis() == Direction.Axis.Z ? face : face.getOpposite();
            case 270:
                return face.getCounterClockWise(Direction.Axis.Z);
            default:
                return face;
        }
    }

    public static Direction shiftDirection(Direction facing, Direction face, int rotation) {
        switch (facing) {
            case NORTH:
                return magicalRotation(face, rotation);
            case SOUTH:
                return face.getAxis() == Direction.Axis.Y
                        ? magicalRotation(face, rotation)
                        : magicalRotation(face, rotation).getOpposite();
            case DOWN:
            case UP:
                return shiftVerticalFacing(facing == Direction.DOWN, face, rotation);
            case WEST:
            case EAST:
                return shiftSideFacing(facing == Direction.WEST, face, rotation);
            default:
                return face;
        }
    }

    private static Direction shiftVerticalFacing(boolean facingDown, Direction face, int rotation) {
        switch (face) {
            case UP:
                return facingDown ? Direction.SOUTH : Direction.NORTH;
            case DOWN:
                return facingDown ? Direction.NORTH : Direction.SOUTH;
            case SOUTH:
                return magicalRotation(facingDown ? Direction.UP : Direction.DOWN, rotation);
            case NORTH:
                return magicalRotation(facingDown ? Direction.DOWN : Direction.UP, rotation);
            default:
                return magicalRotation(face, rotation).getOpposite();
        }
    }

    private static Direction shiftSideFacing(boolean facingWest, Direction face, int rotation) {
        switch (face) {
            case EAST:
                return facingWest ? Direction.SOUTH : Direction.NORTH;
            case WEST:
                return facingWest ? Direction.NORTH : Direction.SOUTH;
            case UP:
            case DOWN:
                return magicalRotation(face, rotation);
            case SOUTH:
                return magicalRotation(facingWest ? Direction.WEST : Direction.EAST, rotation);
            case NORTH:
                return magicalRotation(facingWest ? Direction.EAST : Direction.WEST, rotation);
            default:
                return face;
        }
    }
}
