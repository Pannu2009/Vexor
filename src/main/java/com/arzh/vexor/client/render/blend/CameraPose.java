package com.arzh.vexor.client.render.blend;

/**
 * Where the camera is and where it looks, in world block coordinates.
 * Pure value type: no Minecraft dependency, so the blend core can be
 * unit-tested standalone.
 *
 * @param x        camera position, blocks
 * @param y        camera position, blocks
 * @param z        camera position, blocks
 * @param forwardX view direction; need not be unit length on input,
 *                 it is normalised by {@link #normalised()}
 * @param forwardY view direction
 * @param forwardZ view direction
 */
public record CameraPose(double x, double y, double z,
                         double forwardX, double forwardY, double forwardZ) {

    /** Minecraft section edge length in blocks. */
    static final int SECTION_BLOCKS = 16;

    public CameraPose {
        double len = Math.sqrt(forwardX * forwardX + forwardY * forwardY + forwardZ * forwardZ);
        if (!(len > 0.0) || !Double.isFinite(len)) {
            throw new IllegalArgumentException("forward vector must be finite and non-zero");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("camera position must be finite");
        }
    }

    /** Returns an equivalent pose whose forward vector has unit length. */
    public CameraPose normalised() {
        double len = Math.sqrt(forwardX * forwardX + forwardY * forwardY + forwardZ * forwardZ);
        if (len == 1.0) {
            return this;
        }
        return new CameraPose(x, y, z, forwardX / len, forwardY / len, forwardZ / len);
    }

    /** Section coordinate containing the camera along one axis. */
    static int sectionOf(double coordinate) {
        return Math.floorDiv((int) Math.floor(coordinate), SECTION_BLOCKS);
    }

    public int sectionX() {
        return sectionOf(x);
    }

    public int sectionY() {
        return sectionOf(y);
    }

    public int sectionZ() {
        return sectionOf(z);
    }
}
