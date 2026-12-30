/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec section 4.5.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Objects;

/**
 * Colour multiplier for a tinted quad: packed ARGB for the cell and the
 * quad's tint index (grass, foliage, water, fixed model tints, ...). The
 * host resolves biome colours; the mesher only multiplies. Tint is applied
 * exactly once, here in the mesh, and composes with directional shade and
 * AO in the emitted vertex colour.
 */
public interface TintSource {

    int tintArgb(int x, int y, int z, int tintIndex);

    /** No tinting: opaque white everywhere. */
    TintSource WHITE = new TintSource() {
        @Override
        public int tintArgb(int x, int y, int z, int tintIndex) {
            return 0xFFFFFFFF;
        }
    };

    /**
     * Wraps a source with a 3x3 horizontal box average so biome tint
     * changes blend across a border instead of stepping per block. Samples
     * may fall in the neighbour shell; the wrapped source must answer for
     * shell coordinates too (clamping to the edge colour is fine).
     */
    final class Smoothed implements TintSource {
        private final TintSource base;

        public Smoothed(TintSource base) {
            this.base = Objects.requireNonNull(base, "base");
        }

        @Override
        public int tintArgb(int x, int y, int z, int tintIndex) {
            long a = 0;
            long r = 0;
            long g = 0;
            long b = 0;
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int argb = base.tintArgb(x + dx, y, z + dz, tintIndex);
                    a += (argb >>> 24) & 0xFF;
                    r += (argb >> 16) & 0xFF;
                    g += (argb >> 8) & 0xFF;
                    b += argb & 0xFF;
                }
            }
            return (int) (((a / 9) << 24) | ((r / 9) << 16) | ((g / 9) << 8) | (b / 9));
        }
    }
}
