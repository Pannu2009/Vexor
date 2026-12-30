package com.arzh.vexor.chronictick.util;

/**
 * The six axis-aligned directions, in a fixed 0..5 index order chosen so
 * that {@code index ^ 1} is always the opposite direction and the index
 * fits in 3 bits for packing (see {@link PosPack}).
 *
 * <p>Coordinate convention: +X east, +Y up, +Z south (so north is -Z),
 * matching the usual voxel-world axes.
 */
public enum Direction {
    DOWN(0, -1, 0, Axis.Y),
    UP(0, 1, 0, Axis.Y),
    NORTH(0, 0, -1, Axis.Z),
    SOUTH(0, 0, 1, Axis.Z),
    WEST(-1, 0, 0, Axis.X),
    EAST(1, 0, 0, Axis.X);

    public enum Axis {
        X, Y, Z
    }

    private static final Direction[] VALUES = values();
    /** Horizontal directions in clockwise order viewed from above. */
    private static final Direction[] HORIZONTAL_CW = {NORTH, EAST, SOUTH, WEST};

    private final int dx;
    private final int dy;
    private final int dz;
    private final Axis axis;

    Direction(int dx, int dy, int dz, Axis axis) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.axis = axis;
    }

    public int dx() {
        return dx;
    }

    public int dy() {
        return dy;
    }

    public int dz() {
        return dz;
    }

    public Axis axis() {
        return axis;
    }

    /** Stable 0..5 index; identical to {@link #ordinal()} by construction. */
    public int index() {
        return ordinal();
    }

    public boolean isHorizontal() {
        return axis != Axis.Y;
    }

    public boolean isVertical() {
        return axis == Axis.Y;
    }

    public Direction opposite() {
        return VALUES[ordinal() ^ 1];
    }

    /** 90 degrees clockwise viewed from above; vertical directions return self. */
    public Direction rotateClockwiseY() {
        return switch (this) {
            case NORTH -> EAST;
            case EAST -> SOUTH;
            case SOUTH -> WEST;
            case WEST -> NORTH;
            case DOWN, UP -> this;
        };
    }

    /** 90 degrees counter-clockwise viewed from above; vertical returns self. */
    public Direction rotateCounterClockwiseY() {
        return switch (this) {
            case NORTH -> WEST;
            case WEST -> SOUTH;
            case SOUTH -> EAST;
            case EAST -> NORTH;
            case DOWN, UP -> this;
        };
    }

    /**
     * @throws IllegalArgumentException if {@code index} is outside 0..5
     *                                  (values 6 and 7 fit in 3 bits but name no direction)
     */
    public static Direction fromIndex(int index) {
        if (index < 0 || index >= VALUES.length) {
            throw new IllegalArgumentException("direction index out of range: " + index);
        }
        return VALUES[index];
    }

    /**
     * Direction for a unit axis delta.
     *
     * @throws IllegalArgumentException if the delta is not one of the six unit steps
     */
    public static Direction fromDelta(int dx, int dy, int dz) {
        for (Direction direction : VALUES) {
            if (direction.dx == dx && direction.dy == dy && direction.dz == dz) {
                return direction;
            }
        }
        throw new IllegalArgumentException(
                "not a unit axis delta: (" + dx + ", " + dy + ", " + dz + ")");
    }

    /** Horizontal directions in clockwise order: N, E, S, W. Do not mutate. */
    public static Direction[] horizontalClockwise() {
        return HORIZONTAL_CW.clone();
    }
}
