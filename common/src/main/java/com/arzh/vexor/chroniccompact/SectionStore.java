package com.arzh.vexor.chroniccompact;

import java.util.Arrays;

/**
 * Structure-of-arrays section metadata: parallel primitive columns instead
 * of one object per section.
 *
 * <p>Column layout v2 per row at capacity: stateId int (4 B), biomeId
 * unsigned short (2 B, 0..65535 — registry biome ids are far below that),
 * light byte (1 B, 0..15), flags int bits (4 B) = 11 bytes/row of column
 * storage, down from 13 in v1 (biome was an int column) and versus an
 * object-per-section layout with a header plus four fields and references
 * to reach it. Pair with {@link LongIntMap} keyed by
 * {@link PackedPos#sectionOf(long)} to resolve a section position to its
 * dense row id without boxing.
 *
 * <p>Rows are swap-removed (the last row moves into the gap; callers
 * holding row ids must re-resolve after a removal). Not thread-safe.
 */
public final class SectionStore {
    public static final int FLAG_DIRTY = 1, FLAG_LOADED = 2, FLAG_TICKING = 4;
    public static final int MAX_BIOME_ID = 0xFFFF;

    private int[] stateIds = new int[64];
    private short[] biomeIds = new short[64];
    private byte[] light = new byte[64];
    private int[] flags = new int[64];
    private int size;

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public int capacity() { return stateIds.length; }

    public int add(int stateId, int biomeId, int lightLevel, int rowFlags) {
        checkBiome(biomeId);
        checkLight(lightLevel);
        ensure(size + 1);
        stateIds[size] = stateId;
        biomeIds[size] = (short) biomeId;
        light[size] = (byte) lightLevel;
        flags[size] = rowFlags;
        return size++;
    }

    public int stateId(int row) { check(row); return stateIds[row]; }
    public int biomeId(int row) { check(row); return biomeIds[row] & 0xFFFF; }
    public int light(int row) { check(row); return light[row]; }
    public int flags(int row) { check(row); return flags[row]; }

    public void setStateId(int row, int v) { check(row); stateIds[row] = v; }

    public void setBiomeId(int row, int v) {
        check(row);
        checkBiome(v);
        biomeIds[row] = (short) v;
    }

    public void setLight(int row, int v) {
        check(row);
        checkLight(v);
        light[row] = (byte) v;
    }

    public void setFlags(int row, int v) { check(row); flags[row] = v; }

    public void setFlag(int row, int flag, boolean on) {
        check(row);
        flags[row] = on ? flags[row] | flag : flags[row] & ~flag;
    }

    public boolean hasFlag(int row, int flag) {
        check(row);
        return (flags[row] & flag) != 0;
    }

    public void swapRemove(int row) {
        check(row);
        int last = --size;
        stateIds[row] = stateIds[last];
        biomeIds[row] = biomeIds[last];
        light[row] = light[last];
        flags[row] = flags[last];
    }

    public void clear() { size = 0; }

    /**
     * Shrink column capacity to the live row count (idle maintenance).
     * Rows are live data and are never dropped by trimming; only the spare
     * capacity goes. Owner thread only, like the whole class.
     */
    public void trimCapacity() {
        if (stateIds.length <= size) return;
        int cap = Math.max(16, size);
        stateIds = Arrays.copyOf(stateIds, cap);
        biomeIds = Arrays.copyOf(biomeIds, cap);
        flags = Arrays.copyOf(flags, cap);
        light = Arrays.copyOf(light, cap);
    }

    /** Rough retained bytes of the columns at current capacity (excludes object headers). */
    public long retainedBytes() {
        return 4L * stateIds.length + 2L * biomeIds.length
                + 4L * flags.length + light.length;
    }

    private void ensure(int need) {
        if (need <= stateIds.length) return;
        long cap = Math.max((long) need, stateIds.length * 2L);
        if (cap > Integer.MAX_VALUE - 8)
            throw new OutOfMemoryError("SectionStore too large");
        stateIds = Arrays.copyOf(stateIds, (int) cap);
        biomeIds = Arrays.copyOf(biomeIds, (int) cap);
        flags = Arrays.copyOf(flags, (int) cap);
        light = Arrays.copyOf(light, (int) cap);
    }

    private void check(int row) {
        if (row < 0 || row >= size)
            throw new IndexOutOfBoundsException(row + " of " + size);
    }

    private static void checkLight(int v) {
        if (v < 0 || v > 15) throw new IllegalArgumentException("light " + v);
    }

    private static void checkBiome(int v) {
        if (v < 0 || v > MAX_BIOME_ID)
            throw new IllegalArgumentException("biomeId " + v + " outside 0.." + MAX_BIOME_ID);
    }
}
