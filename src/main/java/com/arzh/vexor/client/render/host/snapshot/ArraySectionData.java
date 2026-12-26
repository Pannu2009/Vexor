package com.arzh.vexor.client.render.host.snapshot;

import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * {@link SectionData} backed by one flat {@code CellView[18^3]} array.
 *
 * <p>Layout: x fastest, then z, then y, each axis shifted by one so the
 * border ring at {@code -1} lands at array index 0. Instances are immutable
 * after {@link SectionBuilder#build(SectionAddress)}: the builder's array is copied
 * on build, so later builder edits (or reuse for another section) never leak
 * into an already-built snapshot. The single exception is the cancellation
 * signal, which is a live {@link BooleanSupplier} by design.
 */
public final class ArraySectionData implements SectionData {

    private static final int CELL_COUNT = SPAN * SPAN * SPAN;

    private final SectionAddress address;
    private final CellView[] cells;
    private final BooleanSupplier cancelled;
    private final int interiorNonAirCount;

    private ArraySectionData(SectionAddress address, CellView[] cells,
                             BooleanSupplier cancelled) {
        this.address = address;
        this.cells = cells;
        this.cancelled = cancelled;
        int count = 0;
        for (int y = 0; y < SIZE; y++) {
            for (int z = 0; z < SIZE; z++) {
                for (int x = 0; x < SIZE; x++) {
                    if (!cells[index(x, y, z)].isAir()) {
                        count++;
                    }
                }
            }
        }
        this.interiorNonAirCount = count;
    }

    private static int index(int x, int y, int z) {
        return ((y + 1) * SPAN + (z + 1)) * SPAN + (x + 1);
    }

    private static void requireInRange(int x, int y, int z) {
        if (!SectionData.inRange(x, y, z)) {
            throw new IndexOutOfBoundsException(
                    "cell coordinates must be -1..16, got ("
                            + x + ", " + y + ", " + z + ")");
        }
    }

    public static SectionBuilder builder() {
        return new SectionBuilder();
    }

    /** Snapshot of a completely empty section (border ring included). */
    public static ArraySectionData empty(SectionAddress address) {
        return builder().build(address);
    }

    @Override
    public SectionAddress address() {
        return address;
    }

    @Override
    public CellView cell(int x, int y, int z) {
        requireInRange(x, y, z);
        return cells[index(x, y, z)];
    }

    @Override
    public boolean cancelled() {
        return cancelled.getAsBoolean();
    }

    /**
     * Non-air cells in the 16^3 interior (border ring not counted: it
     * produces no geometry of its own). Zero means the section can skip
     * meshing entirely.
     */
    public int interiorNonAirCount() {
        return interiorNonAirCount;
    }

    public boolean isEmpty() {
        return interiorNonAirCount == 0;
    }

    @Override
    public String toString() {
        return "ArraySectionData[" + address
                + ", interiorNonAir=" + interiorNonAirCount + "]";
    }

    /**
     * Mutable filler for one snapshot. Starts as all air; the adapter sets
     * every cell it cares about (typically all 18^3, border included).
     * Not thread-safe: fill on one thread, then hand the built snapshot to
     * workers. A builder may be reused after {@link #build} — built
     * snapshots hold their own copy of the cells.
     */
    public static final class SectionBuilder {

        private final CellView[] cells = new CellView[CELL_COUNT];

        private SectionBuilder() {
            Arrays.fill(cells, CellView.air());
        }

        /**
         * Set one cell; coordinates {@code -1..16} per axis, so border-ring
         * cells are set exactly like interior cells.
         *
         * @throws IndexOutOfBoundsException outside {@code -1..16}
         * @throws NullPointerException      if {@code cell} is null
         *                                   (use {@link CellView#air()})
         */
        public SectionBuilder set(int x, int y, int z, CellView cell) {
            requireInRange(x, y, z);
            cells[index(x, y, z)] = Objects.requireNonNull(cell, "cell");
            return this;
        }

        /** Fill the whole 18^3 volume, border ring included. */
        public SectionBuilder fill(CellView cell) {
            Arrays.fill(cells, Objects.requireNonNull(cell, "cell"));
            return this;
        }

        /** Build an immutable snapshot that is never cancelled. */
        public ArraySectionData build(SectionAddress address) {
            return build(address, () -> false);
        }

        /**
         * Build an immutable snapshot whose {@link #cancelled()} follows
         * {@code cancelled} live (typically the bake ticket's state), while
         * the cell data stays frozen.
         */
        public ArraySectionData build(SectionAddress address,
                                      BooleanSupplier cancelled) {
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(cancelled, "cancelled");
            return new ArraySectionData(address, cells.clone(), cancelled);
        }
    }
}
