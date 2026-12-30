package com.arzh.vexor.chronicx.meshing;

/**
 * One of the six axis-aligned faces of a unit cube.
 *
 * <p>Each direction carries its neighbour offset and the four corners of
 * that face on a unit cube whose minimum corner is the origin. Corners are
 * ordered counter-clockwise when the face is viewed from outside the cube,
 * so {@code (v1 - v0) x (v2 - v1)} points along the outward normal.
 */
public enum Direction {
    NEG_X(-1, 0, 0, new int[][] {
            {0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}}),
    POS_X(1, 0, 0, new int[][] {
            {1, 0, 1}, {1, 0, 0}, {1, 1, 0}, {1, 1, 1}}),
    NEG_Y(0, -1, 0, new int[][] {
            {0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}}),
    POS_Y(0, 1, 0, new int[][] {
            {0, 1, 1}, {1, 1, 1}, {1, 1, 0}, {0, 1, 0}}),
    NEG_Z(0, 0, -1, new int[][] {
            {1, 0, 0}, {0, 0, 0}, {0, 1, 0}, {1, 1, 0}}),
    POS_Z(0, 0, 1, new int[][] {
            {0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}});

    private final int dx;
    private final int dy;
    private final int dz;
    private final int[][] corners;

    Direction(int dx, int dy, int dz, int[][] corners) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.corners = corners;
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

    public Direction opposite() {
        switch (this) {
            case NEG_X:
                return POS_X;
            case POS_X:
                return NEG_X;
            case NEG_Y:
                return POS_Y;
            case POS_Y:
                return NEG_Y;
            case NEG_Z:
                return POS_Z;
            case POS_Z:
                return NEG_Z;
            default:
                throw new IllegalStateException("unreachable");
        }
    }

    /**
     * Corner {@code index} (0..3) of this face on the unit cube at
     * ({@code x}, {@code y}, {@code z}), as a fresh {@code {x, y, z}} array.
     */
    public int[] corner(int x, int y, int z, int index) {
        if (index < 0 || index > 3) {
            throw new IllegalArgumentException("corner index out of range: " + index);
        }
        int[] c = corners[index];
        return new int[] {x + c[0], y + c[1], z + c[2]};
    }
}
