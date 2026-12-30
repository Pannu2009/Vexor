package com.arzh.vexor.chronicx.visibility;

/**
 * The six axis-aligned faces of a cubic section.
 *
 * <p>Ordinals are paired so that {@code opposite()} is {@code ordinal() ^ 1}:
 * WEST/EAST, DOWN/UP, NORTH/SOUTH. North is -Z and south is +Z, matching the
 * usual right-handed world convention with +Y up.
 */
public enum Direction {
    WEST(-1, 0, 0),
    EAST(1, 0, 0),
    DOWN(0, -1, 0),
    UP(0, 1, 0),
    NORTH(0, 0, -1),
    SOUTH(0, 0, 1);

    private final int dx;
    private final int dy;
    private final int dz;

    Direction(int dx, int dy, int dz) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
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
        return values()[ordinal() ^ 1];
    }

    /** Bit for this direction in a 6-bit face mask. */
    public int bit() {
        return 1 << ordinal();
    }

    /** Mask with every face bit set. */
    public static final int ALL_FACES_MASK = (1 << 6) - 1;
}
