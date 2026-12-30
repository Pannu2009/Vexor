/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec section 4.4.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

/**
 * Block light and sky light at one cell, each 0..15, as consumed from the
 * game's lighting system. The mesher bakes these into vertices; time-of-day
 * brightness is applied later at draw time, so re-meshing is not needed when
 * the sun moves.
 */
public final class LightSample {

    public static final LightSample ZERO = new LightSample(0, 0);
    public static final LightSample FULL = new LightSample(15, 15);
    /** Fallback for unknown neighbour data: open sky, no block light. */
    public static final LightSample DAYLIGHT = new LightSample(0, 15);

    private final int block;
    private final int sky;

    public LightSample(int block, int sky) {
        if (block < 0 || block > 15 || sky < 0 || sky > 15) {
            throw new IllegalArgumentException(
                    "light out of range 0..15: block=" + block + " sky=" + sky);
        }
        this.block = block;
        this.sky = sky;
    }

    public int block() {
        return block;
    }

    public int sky() {
        return sky;
    }

    /** Packed as {@code sky << 4 | block}, one byte. */
    public int pack() {
        return (sky << 4) | block;
    }

    public static LightSample unpack(int packed) {
        return new LightSample(packed & 0xF, (packed >> 4) & 0xF);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof LightSample)) {
            return false;
        }
        LightSample o = (LightSample) other;
        return block == o.block && sky == o.sky;
    }

    @Override
    public int hashCode() {
        return pack();
    }

    @Override
    public String toString() {
        return "Light[block=" + block + " sky=" + sky + "]";
    }
}
