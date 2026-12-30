package com.arzh.vexor.chronicx.visibility;

import java.util.Objects;

/**
 * One translucent quad reduced to what sorting needs: an id the caller uses
 * to find the real geometry, and the quad's centroid.
 *
 * <p>Sorting by centroid distance is the standard approximation for
 * translucent geometry (the painter's algorithm). It is exact for quads
 * that do not intersect each other and are small relative to their distance
 * from the camera, and it can be wrong for large intersecting quads, where
 * no total order exists anyway without splitting the geometry.
 */
public record TranslucentQuad(int id, double centerX, double centerY, double centerZ) {

    public static TranslucentQuad ofCentroid(int id, double x, double y, double z) {
        return new TranslucentQuad(id, x, y, z);
    }

    /**
     * Quad from four vertices packed as {@code x0,y0,z0, x1,y1,z1, ...}
     * (12 values). The centroid is the plain vertex average, which for a
     * planar quad is the centre of the quad.
     */
    public static TranslucentQuad ofVertices(int id, float[] xyz) {
        Objects.requireNonNull(xyz, "xyz");
        if (xyz.length < 12) {
            throw new IllegalArgumentException("need 12 vertex components, got " + xyz.length);
        }
        double x = 0.0;
        double y = 0.0;
        double z = 0.0;
        for (int v = 0; v < 4; v++) {
            x += xyz[v * 3];
            y += xyz[v * 3 + 1];
            z += xyz[v * 3 + 2];
        }
        return new TranslucentQuad(id, x * 0.25, y * 0.25, z * 0.25);
    }

    /** Squared distance to the camera; ordering by this orders by distance. */
    public double distanceSquaredTo(double camX, double camY, double camZ) {
        double dx = centerX - camX;
        double dy = centerY - camY;
        double dz = centerZ - camZ;
        return dx * dx + dy * dy + dz * dz;
    }
}
