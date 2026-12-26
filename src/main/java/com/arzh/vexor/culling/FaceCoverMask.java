package com.arzh.vexor.culling;

/**
 * Coverage of one block face as a 4x4 grid of cells, one bit per cell.
 * Quarter-face cells (4/16 block) capture common axis-aligned partial
 * shapes exactly; finer shapes must round coverage DOWN (under-claim),
 * because under-claiming only draws an extra face while over-claiming
 * would hide visible geometry.
 */
public record FaceCoverMask(int bits) {

    public static final int CELLS_PER_EDGE = 4;
    public static final int CELL_COUNT = CELLS_PER_EDGE * CELLS_PER_EDGE;
    public static final FaceCoverMask NONE = new FaceCoverMask(0);
    public static final FaceCoverMask FULL = new FaceCoverMask((1 << CELL_COUNT) - 1);

    public FaceCoverMask {
        if (bits < 0 || bits > (1 << CELL_COUNT) - 1) {
            throw new IllegalArgumentException("cover bits out of range: " + bits);
        }
    }

    /** Mask covering rows [rowFrom,rowTo) and columns [colFrom,colTo), 0..4. */
    public static FaceCoverMask rectangle(int colFrom, int rowFrom, int colTo, int rowTo) {
        if (colFrom < 0 || rowFrom < 0 || colTo > CELLS_PER_EDGE || rowTo > CELLS_PER_EDGE
                || colTo < colFrom || rowTo < rowFrom) {
            throw new IllegalArgumentException("bad cover rectangle");
        }
        int bits = 0;
        for (int row = rowFrom; row < rowTo; row++) {
            for (int col = colFrom; col < colTo; col++) {
                bits |= 1 << (row * CELLS_PER_EDGE + col);
            }
        }
        return new FaceCoverMask(bits);
    }

    public boolean coversFully() {
        return bits == FULL.bits;
    }

    public int coveredCells() {
        return Integer.bitCount(bits);
    }

    public FaceCoverMask union(FaceCoverMask other) {
        return new FaceCoverMask(bits | other.bits);
    }
}
