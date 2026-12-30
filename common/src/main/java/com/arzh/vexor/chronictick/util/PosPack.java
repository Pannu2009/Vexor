package com.arzh.vexor.chronictick.util;

/**
 * Fast packing of block positions, chunk/section coordinates, section-local
 * indices and directions into primitive {@code long}/{@code int} values.
 *
 * <p>Block position layout (own design for ChronicTick, 64 bits):
 * <pre>
 *   bits 63..38 : X, 26 bits signed, range [-33,554,432, 33,554,431]
 *   bits 37..26 : Y, 12 bits signed, range [-2,048, 2,047]
 *   bits 25.. 0 : Z, 26 bits signed, range [-33,554,432, 33,554,431]
 * </pre>
 * Each field is stored biased by its minimum (excess-K), so the stored
 * bits are the unsigned rank of the coordinate. Z sits in the low bits so
 * walking a row along Z is a plain {@code +1}, a Y step is
 * {@code +1 << 26} and an X step is {@code +1 << 38}. Because of the bias,
 * neighbour arithmetic is a single addition of a precomputed direction
 * delta (see {@link #offsetUnchecked(long, Direction)}) with no unpacking
 * and no borrow between fields when a coordinate crosses zero; only
 * crossing the outer range edge wraps, which the checked variant rejects.
 *
 * <p>Unchecked offsets wrap into the neighbouring field if a coordinate
 * crosses its range edge; use {@link #offsetChecked} at world borders.
 * All methods are static and allocation-free.
 */
public final class PosPack {

    public static final int XZ_BITS = 26;
    public static final int Y_BITS = 12;
    public static final int XZ_MIN = -(1 << (XZ_BITS - 1));
    public static final int XZ_MAX = (1 << (XZ_BITS - 1)) - 1;
    public static final int Y_MIN = -(1 << (Y_BITS - 1));
    public static final int Y_MAX = (1 << (Y_BITS - 1)) - 1;

    private static final int Y_SHIFT = XZ_BITS;            // 26
    private static final int X_SHIFT = XZ_BITS + Y_BITS;  // 38
    private static final long XZ_MASK = (1L << XZ_BITS) - 1;
    private static final long Y_MASK = (1L << Y_BITS) - 1;

    /** Packed delta per {@link Direction#index()}, for one-add neighbours. */
    private static final long[] DIRECTION_DELTAS = new long[6];

    static {
        for (Direction direction : Direction.values()) {
            DIRECTION_DELTAS[direction.index()] =
                    ((long) direction.dx() << X_SHIFT)
                            + ((long) direction.dy() << Y_SHIFT)
                            + direction.dz();
        }
    }

    private PosPack() {
    }

    // -- block positions -------------------------------------------------

    /**
     * Packs a block position, validating each coordinate's range.
     *
     * @throws IllegalArgumentException if any coordinate is out of range
     */
    public static long pack(int x, int y, int z) {
        if (x < XZ_MIN || x > XZ_MAX || z < XZ_MIN || z > XZ_MAX
                || y < Y_MIN || y > Y_MAX) {
            throw new IllegalArgumentException(
                    "position out of packable range: (" + x + ", " + y + ", " + z + ")");
        }
        return packUnchecked(x, y, z);
    }

    /** Packs without range checks; out-of-range bits are masked off. */
    public static long packUnchecked(int x, int y, int z) {
        return ((long) ((x - XZ_MIN) & (int) XZ_MASK) << X_SHIFT)
                | ((long) ((y - Y_MIN) & (int) Y_MASK) << Y_SHIFT)
                | ((z - XZ_MIN) & XZ_MASK);
    }

    public static int unpackX(long packed) {
        return (int) (packed >>> X_SHIFT) + XZ_MIN;
    }

    public static int unpackY(long packed) {
        return (int) ((packed >>> Y_SHIFT) & Y_MASK) + Y_MIN;
    }

    public static int unpackZ(long packed) {
        return (int) (packed & XZ_MASK) + XZ_MIN;
    }

    public static boolean inRange(int x, int y, int z) {
        return x >= XZ_MIN && x <= XZ_MAX
                && z >= XZ_MIN && z <= XZ_MAX
                && y >= Y_MIN && y <= Y_MAX;
    }

    /**
     * Neighbour position in {@code direction} as one addition.
     * Caller guarantees the result stays inside the packable range.
     */
    public static long offsetUnchecked(long packed, Direction direction) {
        return packed + DIRECTION_DELTAS[direction.index()];
    }

    /** Neighbour by arbitrary delta; same no-overflow guarantee as above. */
    public static long offsetUnchecked(long packed, int dx, int dy, int dz) {
        return packed + ((long) dx << X_SHIFT) + ((long) dy << Y_SHIFT) + dz;
    }

    /**
     * Neighbour position with full range validation.
     *
     * @throws IllegalArgumentException if the result leaves the packable range
     */
    public static long offsetChecked(long packed, int dx, int dy, int dz) {
        return pack(unpackX(packed) + dx, unpackY(packed) + dy, unpackZ(packed) + dz);
    }

    public static long offsetChecked(long packed, Direction direction) {
        return offsetChecked(packed, direction.dx(), direction.dy(), direction.dz());
    }

    public static int manhattanDistance(long a, long b) {
        return Math.abs(unpackX(a) - unpackX(b))
                + Math.abs(unpackY(a) - unpackY(b))
                + Math.abs(unpackZ(a) - unpackZ(b));
    }

    public static int chebyshevDistance(long a, long b) {
        int dx = Math.abs(unpackX(a) - unpackX(b));
        int dy = Math.abs(unpackY(a) - unpackY(b));
        int dz = Math.abs(unpackZ(a) - unpackZ(b));
        return Math.max(dx, Math.max(dy, dz));
    }

    // -- chunk / section coordinates -------------------------------------

    /** Packs chunk coordinates (block >> 4) into one long, X high, Z low. */
    public static long packChunk(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFF_FFFFL);
    }

    public static int unpackChunkX(long packedChunk) {
        return (int) (packedChunk >> 32);
    }

    public static int unpackChunkZ(long packedChunk) {
        return (int) packedChunk;
    }

    public static long chunkOf(long packedPos) {
        return packChunk(unpackX(packedPos) >> 4, unpackZ(packedPos) >> 4);
    }

    /** Section coordinate (block >> 4 on every axis) packed like a position. */
    public static long sectionOf(long packedPos) {
        return packUnchecked(unpackX(packedPos) >> 4,
                unpackY(packedPos) >> 4,
                unpackZ(packedPos) >> 4);
    }

    // -- section-local indices (16 x 16 x 16) -----------------------------
    // Layout: bits 3..0 = x, bits 7..4 = z, bits 11..8 = y.
    // A z-row of 16 is contiguous; a full y-layer is 256 contiguous entries.

    public static int localIndex(int localX, int localY, int localZ) {
        return (localX & 15) | ((localZ & 15) << 4) | ((localY & 15) << 8);
    }

    public static int localIndexOf(long packedPos) {
        return localIndex(unpackX(packedPos), unpackY(packedPos), unpackZ(packedPos));
    }

    public static int localX(int localIndex) {
        return localIndex & 15;
    }

    public static int localZ(int localIndex) {
        return (localIndex >> 4) & 15;
    }

    public static int localY(int localIndex) {
        return (localIndex >> 8) & 15;
    }

    /**
     * Local index of the neighbour cell inside the same 16^3 section,
     * or {@code -1} if the step crosses the section boundary. Lets hot
     * loops stay in flat arrays and only fall back to world coordinates
     * at section edges.
     */
    public static int neighborLocalIndex(int localIndex, Direction direction) {
        int x = localX(localIndex) + direction.dx();
        int y = localY(localIndex) + direction.dy();
        int z = localZ(localIndex) + direction.dz();
        if ((x | y | z) < 0 || x > 15 || y > 15 || z > 15) {
            return -1;
        }
        return x | (z << 4) | (y << 8);
    }

    // -- direction packing ------------------------------------------------

    /** Packs a direction into 3 bits (values 6 and 7 are unused). */
    public static int packDirection(Direction direction) {
        return direction.index();
    }

    public static Direction unpackDirection(int packedDirection) {
        return Direction.fromIndex(packedDirection & 7);
    }

    /**
     * Packs a section-local index (12 bits) and a direction (3 bits) into
     * one int: {@code index | direction << 12}. Handy for queued face /
     * neighbour work items.
     */
    public static int packLocalIndexAndDirection(int localIndex, Direction direction) {
        return (localIndex & 0xFFF) | (direction.index() << 12);
    }

    public static int unpackLocalIndex(int packed) {
        return packed & 0xFFF;
    }

    public static Direction unpackPackedDirection(int packed) {
        return Direction.fromIndex((packed >> 12) & 7);
    }
}
