package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * One emitted face: the unit square on the {@link #direction()} side of the
 * voxel at ({@link #x()}, {@link #y()}, {@link #z()}), in section-local
 * coordinates.
 *
 * <p>A quad is pure geometry plus its render layer. Texture, colour, light
 * and ambient occlusion are the caller's concern and can be attached by
 * looking the voxel up again from these coordinates.
 */
public final class Quad {

    private final int x;
    private final int y;
    private final int z;
    private final Direction direction;
    private final RenderLayer layer;

    public Quad(int x, int y, int z, Direction direction, RenderLayer layer) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.direction = Objects.requireNonNull(direction, "direction");
        this.layer = Objects.requireNonNull(layer, "layer");
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public Direction direction() {
        return direction;
    }

    public RenderLayer layer() {
        return layer;
    }

    /**
     * The four corners of this quad as {@code [4][3]} integer coordinates,
     * counter-clockwise viewed from outside the voxel. Triangulate as
     * (0, 1, 2) and (0, 2, 3).
     */
    public int[][] vertices() {
        int[][] out = new int[4][];
        for (int i = 0; i < 4; i++) {
            out[i] = direction.corner(x, y, z, i);
        }
        return out;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Quad)) {
            return false;
        }
        Quad q = (Quad) other;
        return x == q.x && y == q.y && z == q.z
                && direction == q.direction && layer == q.layer;
    }

    @Override
    public int hashCode() {
        int h = x;
        h = 31 * h + y;
        h = 31 * h + z;
        h = 31 * h + direction.hashCode();
        h = 31 * h + layer.hashCode();
        return h;
    }

    @Override
    public String toString() {
        return "Quad[" + layer + " " + direction + " at " + x + "," + y + "," + z + "]";
    }
}
