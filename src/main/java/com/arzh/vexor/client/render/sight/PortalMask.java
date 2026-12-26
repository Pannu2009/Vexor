package com.arzh.vexor.client.render.sight;

/**
 * Face-to-face sight connectivity of one section, packed in a long.
 *
 * <p>Encoding (invented here): faces are numbered 0=-X, 1=+X, 2=-Y, 3=+Y,
 * 4=-Z, 5=+Z, so the opposite face is {@code face ^ 1} and the axis is
 * {@code face >> 1}. Bit {@code entry * 6 + exit} set means a sight line
 * entering through {@code entry} can leave through {@code exit}. That is
 * 36 bits, hence a long. The mask is computed by whoever bakes the section
 * (bake module); sight only reads it.
 *
 * <p>Fail-open: {@link #OPEN} (everything passable) is the value for
 * sections with no connectivity data, so unknown geometry is drawn, never
 * culled by mistake.
 */
public final class PortalMask {

    public static final int FACES = 6;
    public static final int NEG_X = 0, POS_X = 1, NEG_Y = 2, POS_Y = 3, NEG_Z = 4, POS_Z = 5;

    /** All 36 entry/exit pairs passable. */
    public static final long OPEN = (1L << 36) - 1L;
    /** Nothing passable (fully solid section). */
    public static final long SEALED = 0L;

    private PortalMask() {}

    public static int opposite(int face) {
        checkFace(face);
        return face ^ 1;
    }

    public static long withPassage(long mask, int entryFace, int exitFace) {
        checkFace(entryFace);
        checkFace(exitFace);
        return mask | (1L << (entryFace * FACES + exitFace));
    }

    public static boolean canPass(long mask, int entryFace, int exitFace) {
        checkFace(entryFace);
        checkFace(exitFace);
        return (mask & (1L << (entryFace * FACES + exitFace))) != 0L;
    }

    /**
     * Bitmask of exit faces reachable from an entry face, as 6 bits where
     * bit f means "can leave through face f". Handy for the walker's inner
     * loop: one shift and one AND instead of six bit tests.
     */
    public static int reachableExits(long mask, int entryFace) {
        checkFace(entryFace);
        return (int) ((mask >>> (entryFace * FACES)) & 0x3FL);
    }

    private static void checkFace(int face) {
        if (face < 0 || face >= FACES) {
            throw new IllegalArgumentException("face must be 0..5, got " + face);
        }
    }
}
