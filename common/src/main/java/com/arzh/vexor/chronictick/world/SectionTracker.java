package com.arzh.vexor.chronictick.world;

/**
 * Maintained section counters and column heights (spec 4.3).
 *
 * "Is this section empty" and surface-height queries are answered from
 * counters updated on every block change instead of rescanning. The
 * contract is strict: answers must equal a fresh brute-force scan at
 * all times, including after bulk edits. {@link #verifyAgainstScan()}
 * exists so tests (and debug builds) can check that contract directly.
 *
 * Block ids are plain ints here; id 0 is air. A block counts toward the
 * heightmap when the caller's solidity predicate says so — the tracker
 * stores the per-cell flag it was told at write time, so changing the
 * predicate later cannot silently desync the counters.
 */
public final class SectionTracker {
    public static final int SIZE = 16;
    public static final int CELLS = SIZE * SIZE * SIZE;

    private final int[] blocks = new int[CELLS];
    private final boolean[] countsForHeight = new boolean[CELLS];
    private final int[] columnSolidCount = new int[SIZE * SIZE];
    private final int[] columnTop = new int[SIZE * SIZE]; // local y of top, -1 none
    private int nonAirCount;

    public SectionTracker() {
        java.util.Arrays.fill(columnTop, -1);
    }

    private static int index(int x, int y, int z) {
        check(x); check(y); check(z);
        return (y << 8) | (z << 4) | x;
    }
    private static void check(int v) {
        if (v < 0 || v >= SIZE) throw new IllegalArgumentException("coord " + v);
    }
    private static int column(int x, int z) { return (z << 4) | x; }

    public int get(int x, int y, int z) { return blocks[index(x, y, z)]; }

    /**
     * Write one cell. {@code solidForHeight} is the heightmap predicate
     * result for the new block (ignored for air).
     * @return the previous block id.
     */
    public int set(int x, int y, int z, int blockId, boolean solidForHeight) {
        int i = index(x, y, z);
        int old = blocks[i];
        boolean oldSolid = countsForHeight[i];
        boolean newSolid = blockId != 0 && solidForHeight;
        if (old == blockId && oldSolid == newSolid) return old;

        if (old == 0 && blockId != 0) nonAirCount++;
        if (old != 0 && blockId == 0) nonAirCount--;
        blocks[i] = blockId;
        countsForHeight[i] = newSolid;

        int col = column(x, z);
        if (oldSolid && !newSolid) {
            columnSolidCount[col]--;
            if (columnTop[col] == y) columnTop[col] = rescanColumnTop(x, z);
        } else if (!oldSolid && newSolid) {
            columnSolidCount[col]++;
            if (y > columnTop[col]) columnTop[col] = y;
        }
        return old;
    }

    private int rescanColumnTop(int x, int z) {
        for (int y = SIZE - 1; y >= 0; y--) {
            if (countsForHeight[index(x, y, z)]) return y;
        }
        return -1;
    }

    /**
     * Bulk edit (explosion / piston / fill style): apply many writes,
     * then rebuild counters from a scan. Rebuilding after a bulk edit is
     * the safe path spec 4.3 demands; incremental updates are only
     * trusted for single writes.
     * Each row is {x, y, z, blockId, solidFlag(0/1)}.
     */
    public void bulkSet(int[][] edits) {
        for (int[] e : edits) {
            int i = index(e[0], e[1], e[2]);
            blocks[i] = e[3];
            countsForHeight[i] = e[3] != 0 && e[4] != 0;
        }
        rebuild();
    }

    /** Recompute every counter from the raw cells. */
    public void rebuild() {
        nonAirCount = 0;
        java.util.Arrays.fill(columnSolidCount, 0);
        java.util.Arrays.fill(columnTop, -1);
        for (int y = 0; y < SIZE; y++)
            for (int z = 0; z < SIZE; z++)
                for (int x = 0; x < SIZE; x++) {
                    int i = index(x, y, z);
                    if (blocks[i] != 0) nonAirCount++;
                    if (countsForHeight[i]) {
                        int col = column(x, z);
                        columnSolidCount[col]++;
                        if (y > columnTop[col]) columnTop[col] = y;
                    }
                }
    }

    public boolean isEmpty() { return nonAirCount == 0; }
    public int nonAirCount() { return nonAirCount; }

    /** Local y (0..15) of the highest height-counting block, or -1. */
    public int columnTopY(int x, int z) {
        check(x); check(z);
        return columnTop[column(x, z)];
    }
    public int columnSolidCount(int x, int z) {
        check(x); check(z);
        return columnSolidCount[column(x, z)];
    }

    /**
     * Height answer for a whole column of sections stacked by sectionY:
     * the world y just above the highest counting block, or
     * {@code minY} when the column is entirely empty. Sections must be
     * supplied bottom-to-top with their base world Y.
     */
    public static int surfaceHeight(int[] sectionBaseYs,
                                    SectionTracker[] sections,
                                    int x, int z, int minY) {
        if (sectionBaseYs.length != sections.length)
            throw new IllegalArgumentException("length mismatch");
        for (int s = sections.length - 1; s >= 0; s--) {
            if (sections[s] == null) continue;
            int top = sections[s].columnTopY(x, z);
            if (top >= 0) return sectionBaseYs[s] + top + 1;
        }
        return minY;
    }

    /** True when every maintained counter equals a fresh scan. */
    public boolean verifyAgainstScan() {
        SectionTracker fresh = new SectionTracker();
        System.arraycopy(blocks, 0, fresh.blocks, 0, CELLS);
        System.arraycopy(countsForHeight, 0, fresh.countsForHeight, 0, CELLS);
        fresh.rebuild();
        return fresh.nonAirCount == nonAirCount
                && java.util.Arrays.equals(fresh.columnTop, columnTop)
                && java.util.Arrays.equals(fresh.columnSolidCount, columnSolidCount);
    }
}
